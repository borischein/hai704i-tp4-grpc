package hai704i.agence.grpc;

import com.google.protobuf.ByteString;
import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.ConsulterOffreReponse;
import hai704i.agence.contrat.v1.ConsulterOffreRequete;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.ObtenirPhotoReponse;
import hai704i.agence.contrat.v1.ObtenirPhotoRequete;
import hai704i.agence.contrat.v1.RechercherOffresRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.domaine.ErreurHotel;
import hai704i.agence.domaine.Offres;
import hai704i.agence.domaine.RefusAgence;
import hai704i.agence.service.ServiceAgence;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * La couche d'accès gRPC de l'agence, pour le comparateur. Elle hérite de la classe ENGENDRÉE
 * AgenceImplBase. Chaque appel se termine par EXACTEMENT UN événement terminal.
 */
@Service
public class ServiceAgenceGrpc extends AgenceGrpc.AgenceImplBase {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ServiceAgenceGrpc.class);

    private final ServiceAgence service;

    public ServiceAgenceGrpc(ServiceAgence service) {
        this.service = service;
    }

    // ------------------------------------------------------------------ flux serveur

    /**
     * Chaque offre part dès que son hôtel a répondu ; chaque hôtel en échec est signalé dans le flux.
     * Si le comparateur abandonne (deadline, annulation), plus rien n'est envoyé, et les appels
     * encore en cours vers les hôtels sont annulés avec lui (ils partent dans le Context de cet appel).
     */
    @Override
    public void rechercherOffres(RechercherOffresRequete r, StreamObserver<EvenementRecherche> reponse) {
        ServerCallStreamObserver<EvenementRecherche> flux = (ServerCallStreamObserver<EvenementRecherche>) reponse;
        AtomicInteger offres = new AtomicInteger();
        AtomicInteger echecs = new AtomicInteger();
        long debut = System.nanoTime();
        flux.setOnCancelHandler(() -> JOURNAL.info(
                "RechercherOffres : annulé par le comparateur après {} offre(s) envoyée(s) ; arrêt des envois", offres.get()));
        try {
            service.rechercher(Conversions.versMetier(r.hasSejour(), r.getSejour()),
                    r.hasPrixMaxCentimes() ? r.getPrixMaxCentimes() : null,
                    new ServiceAgence.Recepteur() {
                        @Override
                        public void offre(Offres.Offre o) {
                            if (envoyer(EvenementRecherche.newBuilder().setOffre(Conversions.versMessage(o)).build())) {
                                offres.incrementAndGet();
                            }
                        }

                        @Override
                        public void echec(Offres.EchecHotel e) {
                            JOURNAL.info("RechercherOffres : {} en échec ({}) : {}", e.hotel(), e.nature(), e.detail());
                            if (envoyer(EvenementRecherche.newBuilder().setEchec(Conversions.versMessage(e)).build())) {
                                echecs.incrementAndGet();
                            }
                        }

                        @Override
                        public void fin() {
                            if (flux.isCancelled()) {
                                return;   // l'appel est déjà terminé : aucun événement terminal
                            }
                            flux.onCompleted();
                            JOURNAL.info("RechercherOffres : {} offre(s), {} hôtel(s) en échec, terminé en {} ms",
                                    offres.get(), echecs.get(), (System.nanoTime() - debut) / 1_000_000);
                        }

                        /** Appelé par un seul fil à la fois (ServiceAgence synchronise) ; rien après une annulation. */
                        private boolean envoyer(EvenementRecherche evenement) {
                            if (flux.isCancelled()) {
                                return false;
                            }
                            flux.onNext(evenement);
                            return true;
                        }
                    });
        } catch (RuntimeException e) {
            reponse.onError(versStatut(e));   // demande invalide : aucun hôtel n'a été appelé
        }
    }

    // ------------------------------------------------------------------ unaires

    @Override
    public void consulterOffre(ConsulterOffreRequete r, StreamObserver<ConsulterOffreReponse> reponse) {
        repondre(reponse, () -> ConsulterOffreReponse.newBuilder()
                .setOffre(Conversions.versMessage(service.consulter(r.getOffreId()))).build());
    }

    @Override
    public void obtenirPhoto(ObtenirPhotoRequete r, StreamObserver<ObtenirPhotoReponse> reponse) {
        repondre(reponse, () -> {
            Offres.Photo p = service.photo(r.getOffreId());
            return ObtenirPhotoReponse.newBuilder().setContenu(ByteString.copyFrom(p.contenu()))
                    .setTypeMedia(p.typeMedia()).build();
        });
    }

    @Override
    public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> reponse) {
        repondre(reponse, () -> {
            Offres.Reservation res = service.reserver(r.getIdDemande(), r.getOffreId(), Conversions.versMetier(r.getClient()));
            JOURNAL.info("Reserver : {} pour {} (id_demande {})", res.reference(), r.getOffreId(), r.getIdDemande());
            return ReserverReponse.newBuilder().setReference(res.reference())
                    .setOffre(Conversions.versMessage(res.offre()))
                    .setClient(Conversions.versMessage(res.client())).build();
        });
    }

    // ------------------------------------------------------------------ commun

    private static <T> void repondre(StreamObserver<T> reponse, Supplier<T> calcul) {
        T resultat;
        try {
            resultat = calcul.get();
        } catch (RuntimeException e) {
            reponse.onError(versStatut(e));
            return;
        }
        reponse.onNext(resultat);
        reponse.onCompleted();
    }

    /**
     * Refus de l'agence et erreurs des hôtels deviennent des statuts pour le comparateur.
     * Un hôtel qui ne reconnaît pas l'agence est un défaut de configuration de l'AGENCE : INTERNAL.
     */
    static StatusRuntimeException versStatut(RuntimeException e) {
        if (e instanceof RefusAgence refus) {
            Status s = switch (refus.nature()) {
                case DEMANDE_INVALIDE -> Status.INVALID_ARGUMENT;
                case INTROUVABLE -> Status.NOT_FOUND;
            };
            return s.withDescription(refus.getMessage()).asRuntimeException();
        }
        if (e instanceof ErreurHotel erreur) {
            Status s = switch (erreur.nature()) {
                case DEMANDE_INVALIDE -> Status.INVALID_ARGUMENT;
                case INTROUVABLE -> Status.NOT_FOUND;
                case CHAMBRE_PRISE -> Status.FAILED_PRECONDITION;
                case CLE_DEJA_UTILISEE -> Status.ALREADY_EXISTS;
                case OPERATION_INTERDITE -> Status.PERMISSION_DENIED;
                case AGENCE_REFUSEE, ERREUR_HOTEL -> Status.INTERNAL;
                case INJOIGNABLE -> Status.UNAVAILABLE;
                case DELAI_DEPASSE -> Status.DEADLINE_EXCEEDED;
                case ANNULE -> Status.CANCELLED;
            };
            String detail = erreur.hotel() + " : " + erreur.getMessage();
            if (erreur.nature() == ErreurHotel.Nature.DELAI_DEPASSE) {
                detail += " ; l'opération a pu avoir lieu, la rejouer avec la même id_demande";
            }
            return s.withDescription(detail).asRuntimeException();
        }
        JOURNAL.error("erreur imprévue", e);
        return Status.INTERNAL.withDescription("erreur interne de l'agence").asRuntimeException();
    }
}
