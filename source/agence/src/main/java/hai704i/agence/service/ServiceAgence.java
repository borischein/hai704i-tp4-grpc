package hai704i.agence.service;

import hai704i.agence.domaine.ErreurHotel;
import hai704i.agence.domaine.IdentifiantOffre;
import hai704i.agence.domaine.Offres.EchecHotel;
import hai704i.agence.domaine.Offres.Offre;
import hai704i.agence.domaine.Offres.Personne;
import hai704i.agence.domaine.Offres.Photo;
import hai704i.agence.domaine.Offres.Reservation;
import hai704i.agence.domaine.Offres.Sejour;
import hai704i.agence.domaine.RefusAgence;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Le métier de l'agence : interroger ses hôtels en parallèle et livrer chaque résultat dès qu'il
 * arrive ; retrouver l'hôtel d'une offre ; transmettre une réservation et sa clé de rejeu.
 * Aucune classe gRPC ici.
 */
public class ServiceAgence {

    /** Ce qui reçoit les résultats d'une recherche, au fil de l'eau. Jamais appelé par deux fils à la fois. */
    public interface Recepteur {
        void offre(Offre offre);

        void echec(EchecHotel echec);

        /** Chaque hôtel a répondu ou échoué. */
        void fin();
    }

    private final Map<String, PortHotel> hotels = new LinkedHashMap<>();
    private final Clock horloge;

    public ServiceAgence(Collection<PortHotel> hotels, Clock horloge) {
        hotels.forEach(h -> this.hotels.put(h.cle(), h));
        this.horloge = horloge;
    }

    /**
     * Lance la recherche sur tous les hôtels en même temps et rend la main aussitôt.
     * Le récepteur reçoit les offres d'un hôtel dès que CET hôtel a répondu, sans attendre le plus lent.
     */
    public void rechercher(Sejour sejour, Long prixMaxCentimes, Recepteur recepteur) {
        valider(sejour, prixMaxCentimes);
        if (hotels.isEmpty()) {
            recepteur.fin();
            return;
        }
        AtomicInteger restants = new AtomicInteger(hotels.size());
        for (PortHotel hotel : hotels.values()) {
            hotel.rechercher(sejour, prixMaxCentimes).whenComplete((offres, erreur) -> {
                // les réponses arrivent sur les fils de la bibliothèque, éventuellement en même temps :
                // le récepteur (un StreamObserver au bout) n'accepte qu'un appel à la fois
                synchronized (recepteur) {
                    if (erreur == null) {
                        offres.forEach(recepteur::offre);
                    } else {
                        ErreurHotel e = erreurHotel(hotel, erreur);
                        recepteur.echec(new EchecHotel(hotel.nom(), e.nature(), e.getMessage()));
                    }
                    if (restants.decrementAndGet() == 0) {
                        recepteur.fin();
                    }
                }
            });
        }
    }

    public Offre consulter(String offreId) {
        IdentifiantOffre.Lu lu = lire(offreId);
        return hotel(lu).consulter(lu.idHotel());
    }

    public Photo photo(String offreId) {
        IdentifiantOffre.Lu lu = lire(offreId);
        return hotel(lu).photo(lu.idHotel());
    }

    /** La clé de rejeu du comparateur est transmise TELLE QUELLE à l'hôtel : un rejeu reste un rejeu. */
    public Reservation reserver(String idDemande, String offreId, Personne client) {
        exiger(idDemande != null && !idDemande.isBlank(), "id_demande est obligatoire (clé d'idempotence)");
        exiger(client != null && !client.nom().isBlank() && !client.prenom().isBlank(),
                "le nom et le prénom du client sont obligatoires");
        IdentifiantOffre.Lu lu = lire(offreId);
        return hotel(lu).reserver(idDemande, lu.idHotel(), client);
    }

    public List<String> nomsDesHotels() {
        return hotels.values().stream().map(PortHotel::nom).toList();
    }

    // ------------------------------------------------------------------ règles

    private IdentifiantOffre.Lu lire(String offreId) {
        exiger(offreId != null && !offreId.isBlank(), "offre_id est obligatoire");
        return IdentifiantOffre.lire(offreId)
                .orElseThrow(() -> new RefusAgence(RefusAgence.Nature.INTROUVABLE, "aucune offre " + offreId));
    }

    private PortHotel hotel(IdentifiantOffre.Lu lu) {
        PortHotel h = hotels.get(lu.cleHotel());
        if (h == null) {
            throw new RefusAgence(RefusAgence.Nature.INTROUVABLE, "aucun hôtel « " + lu.cleHotel() + " » dans cette agence");
        }
        return h;
    }

    /** Une demande manifestement mal formée est refusée une fois, plutôt que par chaque hôtel. */
    private void valider(Sejour s, Long prixMax) {
        exiger(s != null && s.arrivee() != null && s.depart() != null,
                "séjour incomplet : arrivée et départ sont obligatoires");
        exiger(s.depart().isAfter(s.arrivee()), "dates incohérentes : le départ doit suivre l'arrivée");
        exiger(!s.arrivee().isBefore(LocalDate.now(horloge)), "date d'arrivée passée : " + s.arrivee());
        exiger(s.personnes() >= 1, "nombre de personnes impossible : " + s.personnes());
        exiger(prixMax == null || prixMax >= 0, "prix maximal négatif");
    }

    private static ErreurHotel erreurHotel(PortHotel hotel, Throwable t) {
        Throwable cause = t instanceof CompletionException && t.getCause() != null ? t.getCause() : t;
        return cause instanceof ErreurHotel e ? e
                : new ErreurHotel(ErreurHotel.Nature.ERREUR_HOTEL, hotel.nom(), cause.toString(), cause);
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new RefusAgence(RefusAgence.Nature.DEMANDE_INVALIDE, message);
        }
    }
}
