package hai704i.agence.hotels;

import com.google.type.Date;
import hai704i.agence.domaine.ErreurHotel;
import hai704i.agence.domaine.ErreurHotel.Nature;
import hai704i.agence.domaine.IdentifiantOffre;
import hai704i.agence.domaine.Offres;
import hai704i.agence.service.PortHotel;
import hai704i.hotel.contrat.v1.ConsulterOffreReponse;
import hai704i.hotel.contrat.v1.ConsulterOffreRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.InfosHotel;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.Personne;
import hai704i.hotel.contrat.v1.RechercherOffresReponse;
import hai704i.hotel.contrat.v1.RechercherOffresRequete;
import hai704i.hotel.contrat.v1.ReserverReponse;
import hai704i.hotel.contrat.v1.ReserverRequete;
import hai704i.hotel.contrat.v1.Sejour;
import io.grpc.Channel;
import io.grpc.ClientInterceptor;
import io.grpc.Metadata;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.MetadataUtils;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * La couche client gRPC vers UN hôtel : TOUT ce qui touche au contrat de l'hôtel est ici.
 *
 * <p>Le canal est fourni (créé une fois par AnnuaireHotels). Chaque appel porte les métadonnées
 * d'identité de l'agence et une deadline ; chaque statut d'échec devient une {@link ErreurHotel}.
 */
public class ClientHotelGrpc implements PortHotel {

    static final Metadata.Key<String> ID = Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER);
    static final Metadata.Key<String> SECRET = Metadata.Key.of("x-agence-secret", Metadata.ASCII_STRING_MARSHALLER);

    private final String cle;
    private final String nom;
    private final Duration delai;
    private final HotelGrpc.HotelStub asynchrone;
    private final HotelGrpc.HotelBlockingStub bloquant;

    public ClientHotelGrpc(String cle, String nom, Channel canal, String agenceId, String secret, Duration delai) {
        this.cle = cle;
        this.nom = nom;
        this.delai = delai;
        Metadata identite = new Metadata();
        identite.put(ID, agenceId);
        identite.put(SECRET, secret);
        ClientInterceptor joindre = MetadataUtils.newAttachHeadersInterceptor(identite);
        // les stubs sont légers et immuables ; la deadline s'ajoute à CHAQUE appel (withDeadlineAfter)
        this.asynchrone = HotelGrpc.newStub(canal).withInterceptors(joindre);
        this.bloquant = HotelGrpc.newBlockingStub(canal).withInterceptors(joindre);
    }

    @Override
    public String cle() {
        return cle;
    }

    @Override
    public String nom() {
        return nom;
    }

    /**
     * Stub ASYNCHRONE : l'appel rend la main tout de suite, la réponse arrive sur un fil de la
     * bibliothèque. C'est ce qui permet d'interroger tous les hôtels en même temps.
     * L'appel part dans le Context courant : si le comparateur annule, l'appel à l'hôtel l'est aussi.
     */
    @Override
    public CompletableFuture<List<Offres.Offre>> rechercher(Offres.Sejour sejour, Long prixMaxCentimes) {
        RechercherOffresRequete.Builder r = RechercherOffresRequete.newBuilder().setSejour(versMessage(sejour));
        if (prixMaxCentimes != null) {
            r.setPrixMaxCentimes(prixMaxCentimes);
        }
        CompletableFuture<List<Offres.Offre>> resultat = new CompletableFuture<>();
        asynchrone.withDeadlineAfter(delai.toMillis(), TimeUnit.MILLISECONDS)
                .rechercherOffres(r.build(), new StreamObserver<>() {
                    private RechercherOffresReponse reponse;

                    @Override
                    public void onNext(RechercherOffresReponse v) {
                        reponse = v;
                    }

                    @Override
                    public void onError(Throwable t) {
                        resultat.completeExceptionally(traduire(t));
                    }

                    @Override
                    public void onCompleted() {
                        resultat.complete(reponse.getOffresList().stream()
                                .map(o -> versMetier(reponse.getHotel(), o)).toList());
                    }
                });
        return resultat;
    }

    @Override
    public Offres.Offre consulter(String idHotel) {
        ConsulterOffreReponse r = appeler(() -> bloquant.withDeadlineAfter(delai.toMillis(), TimeUnit.MILLISECONDS)
                .consulterOffre(ConsulterOffreRequete.newBuilder().setOffreId(idHotel).build()));
        return versMetier(r.getHotel(), r.getOffre());
    }

    @Override
    public Offres.Photo photo(String idHotel) {
        ObtenirPhotoReponse r = appeler(() -> bloquant.withDeadlineAfter(delai.toMillis(), TimeUnit.MILLISECONDS)
                .obtenirPhoto(ObtenirPhotoRequete.newBuilder().setOffreId(idHotel).build()));
        return new Offres.Photo(r.getContenu().toByteArray(), r.getTypeMedia());
    }

    /** La clé de rejeu part telle quelle : renvoyer la même demande rend la même réservation. */
    @Override
    public Offres.Reservation reserver(String idDemande, String idHotel, Offres.Personne client) {
        ReserverReponse r = appeler(() -> bloquant.withDeadlineAfter(delai.toMillis(), TimeUnit.MILLISECONDS)
                .reserver(ReserverRequete.newBuilder()
                        .setIdDemande(idDemande)
                        .setOffreId(idHotel)
                        .setClient(Personne.newBuilder().setNom(client.nom()).setPrenom(client.prenom()))
                        .build()));
        return new Offres.Reservation(r.getReference(), versMetier(r.getHotel(), r.getOffre()),
                new Offres.Personne(r.getClient().getNom(), r.getClient().getPrenom()));
    }

    // ------------------------------------------------------------------ traduction

    private <T> T appeler(Supplier<T> appel) {
        try {
            return appel.get();
        } catch (StatusRuntimeException e) {
            throw traduire(e);
        }
    }

    /** Le statut de l'hôtel devient une erreur dans le vocabulaire de l'agence : refus ou panne. */
    ErreurHotel traduire(Throwable t) {
        Status s = Status.fromThrowable(t);
        String detail = s.getDescription() == null ? s.getCode().toString() : s.getDescription();
        Nature nature = switch (s.getCode()) {
            case INVALID_ARGUMENT -> Nature.DEMANDE_INVALIDE;
            case NOT_FOUND -> Nature.INTROUVABLE;
            case FAILED_PRECONDITION -> Nature.CHAMBRE_PRISE;
            case ALREADY_EXISTS -> Nature.CLE_DEJA_UTILISEE;
            case UNAUTHENTICATED -> Nature.AGENCE_REFUSEE;
            case PERMISSION_DENIED -> Nature.OPERATION_INTERDITE;
            case UNAVAILABLE -> Nature.INJOIGNABLE;
            case DEADLINE_EXCEEDED -> Nature.DELAI_DEPASSE;
            case CANCELLED -> Nature.ANNULE;
            default -> Nature.ERREUR_HOTEL;
        };
        if (nature == Nature.INJOIGNABLE) {
            detail = "hôtel injoignable (arrêté ou mauvaise adresse)";
        } else if (nature == Nature.DELAI_DEPASSE) {
            detail = "pas de réponse dans le délai de " + delai.toMillis() + " ms";
        } else if (nature == Nature.AGENCE_REFUSEE) {
            detail = "l'hôtel refuse l'identité de l'agence (" + detail + ")";
        }
        return new ErreurHotel(nature, nom, detail, t);
    }

    private static Sejour versMessage(Offres.Sejour s) {
        Sejour.Builder b = Sejour.newBuilder().setPersonnes(s.personnes());
        if (s.arrivee() != null) {
            b.setArrivee(versMessage(s.arrivee()));
        }
        if (s.depart() != null) {
            b.setDepart(versMessage(s.depart()));
        }
        return b.build();
    }

    private static Date versMessage(LocalDate d) {
        return Date.newBuilder().setYear(d.getYear()).setMonth(d.getMonthValue()).setDay(d.getDayOfMonth()).build();
    }

    private static LocalDate versDate(Date d) {
        return LocalDate.of(d.getYear(), d.getMonth(), d.getDay());
    }

    /** Une offre de l'hôtel devient une offre de l'agence, avec un identifiant propre à l'agence. */
    private Offres.Offre versMetier(InfosHotel h, Offre o) {
        Offres.InfosHotel hotel = new Offres.InfosHotel(h.getNom(), h.getCategorie(), new Offres.Adresse(
                h.getAdresse().getPays(), h.getAdresse().getVille(), h.getAdresse().getRue(), h.getAdresse().getNumero()));
        return new Offres.Offre(IdentifiantOffre.composer(cle, o.getId()), hotel, o.getTypeChambre(), o.getLits(),
                new Offres.Sejour(versDate(o.getSejour().getArrivee()), versDate(o.getSejour().getDepart()),
                        o.getSejour().getPersonnes()),
                o.getNuits(), o.getPrixSejourCentimes());
    }
}
