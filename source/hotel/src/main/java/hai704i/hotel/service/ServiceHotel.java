package hai704i.hotel.service;

import static hai704i.hotel.service.RefusHotel.Nature.AGENCE_NON_RECONNUE;
import static hai704i.hotel.service.RefusHotel.Nature.CHAMBRE_PRISE;
import static hai704i.hotel.service.RefusHotel.Nature.CLE_DEJA_UTILISEE;
import static hai704i.hotel.service.RefusHotel.Nature.DEMANDE_INVALIDE;
import static hai704i.hotel.service.RefusHotel.Nature.INTROUVABLE;
import static hai704i.hotel.service.RefusHotel.Nature.OPERATION_INTERDITE;

import hai704i.hotel.domaine.AgencePartenaire;
import hai704i.hotel.domaine.CatalogueHotel;
import hai704i.hotel.domaine.Chambre;
import hai704i.hotel.domaine.IdentifiantOffre;
import hai704i.hotel.domaine.InfosHotel;
import hai704i.hotel.domaine.Offre;
import hai704i.hotel.domaine.Personne;
import hai704i.hotel.domaine.Photo;
import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Les règles de l'hôtel.
 *
 * <p>Aucune classe gRPC ni Protobuf ici : ce service rend des objets du métier ou lève un
 * {@link RefusHotel}. Il serait le même derrière le contrôleur REST du TP 3.
 */
public class ServiceHotel {

    private final CatalogueHotel catalogue;
    private final ReservationDepot depot;
    private final SourcePhotos photos;
    private final Clock horloge;

    public ServiceHotel(CatalogueHotel catalogue, ReservationDepot depot, SourcePhotos photos, Clock horloge) {
        this.catalogue = catalogue;
        this.depot = depot;
        this.photos = photos;
        this.horloge = horloge;
    }

    public InfosHotel infos() {
        return catalogue.infos();
    }

    /** L'agence partenaire qui présente cette identité ; même refus que l'agence soit inconnue ou le secret faux. */
    public AgencePartenaire identifier(String agenceId, String secret) {
        if (agenceId == null || agenceId.isBlank() || secret == null || secret.isBlank()) {
            throw new RefusHotel(AGENCE_NON_RECONNUE,
                    "identité de l'agence absente (métadonnées x-agence-id et x-agence-secret)");
        }
        return catalogue.agence(agenceId)
                .filter(a -> a.secretCorrect(secret))
                .orElseThrow(() -> new RefusHotel(AGENCE_NON_RECONNUE,
                        "agence inconnue ou secret invalide : " + agenceId));
    }

    /** Les chambres libres pour ce séjour, au tarif de l'agence, de la moins chère à la plus chère. */
    public List<Offre> rechercher(AgencePartenaire agence, Sejour sejour, Long prixMaxCentimes) {
        valider(sejour);
        if (prixMaxCentimes != null && prixMaxCentimes < 0) {
            throw new RefusHotel(DEMANDE_INVALIDE, "prix maximal négatif : " + prixMaxCentimes);
        }
        return catalogue.chambres().stream()
                .filter(c -> c.lits() >= sejour.personnes())
                .filter(c -> !depot.chambreOccupee(c.numero(), sejour))
                .map(c -> offre(agence, c, sejour))
                .filter(o -> prixMaxCentimes == null || o.prixCentimes() <= prixMaxCentimes)
                .sorted(Comparator.comparingLong(Offre::prixCentimes))
                .toList();
    }

    /** Le détail d'une offre encore libre, au tarif de l'agence. */
    public Offre consulter(AgencePartenaire agence, String offreId) {
        IdentifiantOffre.Lu lu = lireOffre(offreId);
        Chambre chambre = chambre(lu);
        validerPourChambre(lu.sejour(), chambre);
        if (depot.chambreOccupee(chambre.numero(), lu.sejour())) {
            throw new RefusHotel(CHAMBRE_PRISE, "la chambre de l'offre " + offreId
                    + " est déjà réservée pour au moins une de ces nuits");
        }
        return offre(agence, chambre, lu.sejour());
    }

    public Photo photo(String offreId) {
        Chambre chambre = chambre(lireOffre(offreId));
        return photos.photo(chambre).orElseThrow(() -> new RefusHotel(INTROUVABLE,
                "aucune photo pour la chambre de l'offre " + offreId));
    }

    /**
     * Réserve une offre. Rejouer la même demande (même agence, même idDemande, même offre) rend la
     * réservation déjà faite, sans en créer une seconde : c'est ce qui rend le réessai sûr.
     *
     * <p>synchronized : un seul processus par hôtel, donc vérifier puis écrire ne peut pas être
     * entrelacé avec une autre réservation de la même chambre.
     */
    public synchronized Reservation reserver(AgencePartenaire agence, String idDemande, String offreId,
                                             Personne client) {
        if (!agence.peutReserver()) {
            throw new RefusHotel(OPERATION_INTERDITE,
                    "l'agence " + agence.id() + " n'est pas autorisée à réserver dans cet hôtel");
        }
        exiger(idDemande != null && !idDemande.isBlank(), "id_demande est obligatoire (clé d'idempotence)");
        Optional<Reservation> dejaFaite = depot.parCle(agence.id(), idDemande);
        if (dejaFaite.isPresent()) {
            if (dejaFaite.get().offreId().equals(offreId)) {
                return dejaFaite.get();   // un rejeu : la même réservation, aucune écriture
            }
            throw new RefusHotel(CLE_DEJA_UTILISEE, "id_demande " + idDemande
                    + " a déjà servi pour une autre offre (" + dejaFaite.get().reference() + ")");
        }
        exiger(client != null && !client.nom().isBlank(), "le nom du client est obligatoire");
        exiger(!client.prenom().isBlank(), "le prénom du client est obligatoire");
        IdentifiantOffre.Lu lu = lireOffre(offreId);
        Chambre chambre = chambre(lu);
        validerPourChambre(lu.sejour(), chambre);
        if (depot.chambreOccupee(chambre.numero(), lu.sejour())) {
            throw new RefusHotel(CHAMBRE_PRISE, "chambre " + chambre.numero()
                    + " déjà réservée pour au moins une nuit du " + lu.sejour().arrivee()
                    + " au " + lu.sejour().depart());
        }
        long prix = agence.prixSejour(chambre.prixBaseCentimes(), lu.sejour().nuits());
        return depot.enregistrer(new Reservation(null, agence.id(), idDemande, chambre.numero(),
                lu.sejour(), prix, client));
    }

    /** L'offre telle qu'elle a été réservée : au prix enregistré, même si le tarif a changé depuis. */
    public Offre offreReservee(Reservation r) {
        Chambre chambre = catalogue.chambre(r.numeroChambre())
                .orElseThrow(() -> new RefusHotel(INTROUVABLE, "aucune chambre " + r.numeroChambre()));
        return new Offre(r.offreId(), chambre, r.sejour(), r.prixCentimes());
    }

    // ------------------------------------------------------------------ règles

    private Offre offre(AgencePartenaire agence, Chambre chambre, Sejour sejour) {
        return new Offre(IdentifiantOffre.composer(chambre.numero(), sejour), chambre, sejour,
                agence.prixSejour(chambre.prixBaseCentimes(), sejour.nuits()));
    }

    private IdentifiantOffre.Lu lireOffre(String offreId) {
        exiger(offreId != null && !offreId.isBlank(), "offre_id est obligatoire");
        return IdentifiantOffre.lire(offreId)
                .orElseThrow(() -> new RefusHotel(INTROUVABLE, "aucune offre " + offreId));
    }

    private Chambre chambre(IdentifiantOffre.Lu lu) {
        return catalogue.chambre(lu.numeroChambre())
                .orElseThrow(() -> new RefusHotel(INTROUVABLE, "aucune chambre " + lu.numeroChambre()));
    }

    private void valider(Sejour s) {
        exiger(s != null && s.arrivee() != null && s.depart() != null,
                "séjour incomplet : arrivée et départ sont obligatoires");
        exiger(s.depart().isAfter(s.arrivee()),
                "dates incohérentes : le départ (" + s.depart() + ") doit suivre l'arrivée (" + s.arrivee() + ")");
        exiger(!s.arrivee().isBefore(LocalDate.now(horloge)), "date d'arrivée passée : " + s.arrivee());
        exiger(s.personnes() >= 1, "nombre de personnes impossible : " + s.personnes());
    }

    private void validerPourChambre(Sejour s, Chambre chambre) {
        valider(s);
        exiger(s.personnes() <= chambre.lits(), "nombre de personnes impossible : " + s.personnes()
                + " pour une chambre de " + chambre.lits() + " lit(s)");
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new RefusHotel(DEMANDE_INVALIDE, message);
        }
    }
}
