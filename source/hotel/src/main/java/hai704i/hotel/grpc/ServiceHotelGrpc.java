package hai704i.hotel.grpc;

import com.google.protobuf.ByteString;
import hai704i.hotel.contrat.v1.ConsulterOffreReponse;
import hai704i.hotel.contrat.v1.ConsulterOffreRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.RechercherOffresReponse;
import hai704i.hotel.contrat.v1.RechercherOffresRequete;
import hai704i.hotel.contrat.v1.ReserverReponse;
import hai704i.hotel.contrat.v1.ReserverRequete;
import hai704i.hotel.domaine.AgencePartenaire;
import hai704i.hotel.domaine.Offre;
import hai704i.hotel.domaine.Photo;
import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.service.RefusHotel;
import hai704i.hotel.service.ServiceHotel;
import io.grpc.Context;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.StreamObserver;
import java.time.Duration;
import java.util.List;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * La couche d'accès gRPC de l'hôtel. Elle hérite de la classe ENGENDRÉE HotelImplBase ;
 * bean Spring, elle est enregistrée toute seule dans le serveur par le démarreur gRPC.
 *
 * <p>Son travail : identifier l'agence, traduire le message en appel du service métier, puis le
 * résultat ou le refus en réponse gRPC. Chaque appel se termine par EXACTEMENT UN événement terminal.
 */
@Service
public class ServiceHotelGrpc extends HotelGrpc.HotelImplBase {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ServiceHotelGrpc.class);

    private final ServiceHotel service;
    /** Lenteur simulée avant chaque réponse (hôtel surchargé) : 0 en temps normal. */
    private final Duration lenteur;

    public ServiceHotelGrpc(ServiceHotel service, @Value("${hotel.lenteur:0ms}") Duration lenteur) {
        this.service = service;
        this.lenteur = lenteur;
    }

    @Override
    public void rechercherOffres(RechercherOffresRequete r, StreamObserver<RechercherOffresReponse> reponse) {
        repondre(reponse, () -> {
            AgencePartenaire agence = agence();
            List<Offre> offres = service.rechercher(agence,
                    Conversions.versMetier(r.hasSejour(), r.getSejour()),
                    r.hasPrixMaxCentimes() ? r.getPrixMaxCentimes() : null);   // optional : absent != 0
            return RechercherOffresReponse.newBuilder()
                    .setHotel(Conversions.versMessage(service.infos()))
                    .addAllOffres(offres.stream().map(Conversions::versMessage).toList())
                    .build();
        });
    }

    @Override
    public void consulterOffre(ConsulterOffreRequete r, StreamObserver<ConsulterOffreReponse> reponse) {
        repondre(reponse, () -> ConsulterOffreReponse.newBuilder()
                .setHotel(Conversions.versMessage(service.infos()))
                .setOffre(Conversions.versMessage(service.consulter(agence(), r.getOffreId())))
                .build());
    }

    @Override
    public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> reponse) {
        repondre(reponse, () -> {
            agence();   // une photo n'est montrée qu'à une agence partenaire
            Photo photo = service.photo(r.getOffreId());
            return ObtenirPhotoReponse.newBuilder()
                    .setContenu(ByteString.copyFrom(photo.contenu()))
                    .setTypeMedia(photo.typeMedia())
                    .build();
        });
    }

    @Override
    public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> reponse) {
        repondre(reponse, () -> {
            AgencePartenaire agence = agence();
            Reservation res = service.reserver(agence, r.getIdDemande(), r.getOffreId(),
                    Conversions.versMetier(r.getClient()));
            JOURNAL.info("Reserver : {} pour {} (agence {}, id_demande {})", res.reference(),
                    res.offreId(), agence.id(), res.idDemande());
            Offre offre = service.offreReservee(res);
            return ReserverReponse.newBuilder()
                    .setReference(res.reference())
                    .setHotel(Conversions.versMessage(service.infos()))
                    .setOffre(Conversions.versMessage(offre))
                    .setClient(Conversions.versMessage(res.client()))
                    .build();
        });
    }

    // ------------------------------------------------------------------ commun

    /** L'agence qui appelle, lue dans le Context (copiée des métadonnées par IdentiteAgence). */
    private AgencePartenaire agence() {
        return service.identifier(IdentiteAgence.ID.get(), IdentiteAgence.SECRET.get());
    }

    /**
     * Calcule la réponse, PUIS l'envoie : le calcul peut échouer, l'envoi n'est fait que s'il a réussi.
     * Ainsi onError et onCompleted ne se suivent jamais.
     */
    private <T> void repondre(StreamObserver<T> reponse, Supplier<T> calcul) {
        simulerLenteur();
        T resultat;
        try {
            resultat = calcul.get();
        } catch (RuntimeException e) {
            reponse.onError(versStatut(e));
            return;
        }
        if (Context.current().isCancelled()) {
            // deadline expirée côté client : le travail est fait, mais personne n'attend plus la réponse
            JOURNAL.info("réponse prête mais abandonnée : l'appel est déjà annulé");
            return;
        }
        reponse.onNext(resultat);
        reponse.onCompleted();
    }

    /** Le refus métier devient un statut choisi ; tout le reste devient INTERNAL, sans détail interne. */
    static StatusRuntimeException versStatut(RuntimeException e) {
        if (e instanceof RefusHotel refus) {
            Status statut = switch (refus.nature()) {
                case DEMANDE_INVALIDE -> Status.INVALID_ARGUMENT;
                case INTROUVABLE -> Status.NOT_FOUND;
                case CHAMBRE_PRISE -> Status.FAILED_PRECONDITION;
                case CLE_DEJA_UTILISEE -> Status.ALREADY_EXISTS;
                case AGENCE_NON_RECONNUE -> Status.UNAUTHENTICATED;
                case OPERATION_INTERDITE -> Status.PERMISSION_DENIED;
            };
            return statut.withDescription(refus.getMessage()).asRuntimeException();
        }
        JOURNAL.error("erreur imprévue", e);
        return Status.INTERNAL.withDescription("erreur interne de l'hôtel").asRuntimeException();
    }

    private void simulerLenteur() {
        if (lenteur.isZero()) {
            return;
        }
        try {
            Thread.sleep(lenteur.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
