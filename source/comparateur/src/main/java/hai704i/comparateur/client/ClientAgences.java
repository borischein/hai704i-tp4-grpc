package hai704i.comparateur.client;

import com.google.type.Date;
import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.ConsulterOffreRequete;
import hai704i.agence.contrat.v1.EchecHotel;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.ObtenirPhotoReponse;
import hai704i.agence.contrat.v1.ObtenirPhotoRequete;
import hai704i.agence.contrat.v1.Offre;
import hai704i.agence.contrat.v1.Personne;
import hai704i.agence.contrat.v1.RechercherOffresRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.comparateur.client.EchecComparateur.Nature;
import hai704i.comparateur.modele.Vues.OffreVue;
import hai704i.comparateur.modele.Vues.PhotoVue;
import hai704i.comparateur.modele.Vues.ReservationVue;
import io.grpc.Channel;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.stub.ClientCallStreamObserver;
import io.grpc.stub.ClientResponseObserver;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/**
 * La couche client du comparateur : TOUT ce qui touche à gRPC côté comparateur est ici.
 *
 * <p>Elle reçoit un canal par agence, déjà construit (une seule fois, par Application). Chaque appel
 * porte une deadline ; chaque statut d'échec est traduit en {@link EchecComparateur}. La console
 * ne construit aucun message et ne voit aucun statut.
 */
public class ClientAgences {

    /** Une agence configurée : son nom, et le canal vers elle. */
    public record Agence(String cle, String nom, Channel canal) {
    }

    private final Map<String, Agence> agences = new LinkedHashMap<>();
    private final long delaiRechercheMs;
    private final long delaiAppelMs;

    public ClientAgences(List<Agence> agences, long delaiRechercheMs, long delaiAppelMs) {
        agences.forEach(a -> this.agences.put(a.cle(), a));
        this.delaiRechercheMs = delaiRechercheMs;
        this.delaiAppelMs = delaiAppelMs;
    }

    public List<String> nomsDesAgences() {
        return agences.values().stream().map(Agence::nom).toList();
    }

    // ------------------------------------------------------------------ recherche en flux

    /** Une recherche en cours sur toutes les agences : on peut l'attendre, ou l'annuler. */
    public static final class Recherche {
        private final CountDownLatch fin;
        private final List<ClientCallStreamObserver<?>> appels = new CopyOnWriteArrayList<>();
        private volatile boolean annulee;

        private Recherche(int agences) {
            this.fin = new CountDownLatch(agences);
        }

        /** Annule les appels encore ouverts : chaque agence en est prévenue et cesse d'envoyer. */
        public void annuler() {
            annulee = true;
            appels.forEach(a -> a.cancel("le comparateur n'attend plus d'offres", null));
        }

        /** Attend que chaque agence ait terminé ou échoué ; la deadline de chaque appel borne l'attente. */
        public boolean attendre(long ms) throws InterruptedException {
            return fin.await(ms, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * Interroge TOUTES les agences en même temps, par le stub ASYNCHRONE : chaque offre est passée
     * à l'écouteur dès qu'elle arrive, quelle que soit l'agence. Rend la main tout de suite.
     */
    public Recherche rechercher(LocalDate arrivee, LocalDate depart, int personnes, Long prixMaxCentimes,
                                EcouteurRecherche ecouteur) {
        RechercherOffresRequete.Builder r = RechercherOffresRequete.newBuilder().setSejour(Sejour.newBuilder()
                .setArrivee(date(arrivee)).setDepart(date(depart)).setPersonnes(personnes));
        if (prixMaxCentimes != null) {
            r.setPrixMaxCentimes(prixMaxCentimes);
        }
        RechercherOffresRequete requete = r.build();
        Recherche recherche = new Recherche(agences.size());
        for (Agence agence : agences.values()) {
            AgenceGrpc.newStub(agence.canal())
                    .withDeadlineAfter(delaiRechercheMs, TimeUnit.MILLISECONDS)
                    .rechercherOffres(requete, new ClientResponseObserver<RechercherOffresRequete, EvenementRecherche>() {
                        @Override
                        public void beforeStart(ClientCallStreamObserver<RechercherOffresRequete> appel) {
                            recherche.appels.add(appel);
                        }

                        @Override
                        public void onNext(EvenementRecherche e) {
                            synchronized (ecouteur) {
                                if (e.hasOffre()) {
                                    ecouteur.offre(vue(agence, e.getOffre()));
                                } else if (e.hasEchec()) {
                                    EchecHotel echec = e.getEchec();
                                    ecouteur.echecHotel(agence.nom(), echec.getHotel(), cause(echec), echec.getDetail());
                                }
                            }
                        }

                        @Override
                        public void onError(Throwable t) {
                            synchronized (ecouteur) {
                                if (recherche.annulee && Status.fromThrowable(t).getCode() == Status.Code.CANCELLED) {
                                    ecouteur.finAgence(agence.nom(), true);
                                } else {
                                    ecouteur.echecAgence(agence.nom(), traduire(agence, t));
                                }
                            }
                            recherche.fin.countDown();
                        }

                        @Override
                        public void onCompleted() {
                            synchronized (ecouteur) {
                                ecouteur.finAgence(agence.nom(), false);
                            }
                            recherche.fin.countDown();
                        }
                    });
        }
        return recherche;
    }

    // ------------------------------------------------------------------ unaires (stub bloquant)

    public OffreVue consulter(OffreVue offre) {
        Agence agence = agence(offre.cleAgence());
        return vue(agence, appeler(agence, () -> stub(agence)
                .consulterOffre(ConsulterOffreRequete.newBuilder().setOffreId(offre.id()).build())).getOffre());
    }

    public PhotoVue photo(OffreVue offre) {
        Agence agence = agence(offre.cleAgence());
        ObtenirPhotoReponse r = appeler(agence, () -> stub(agence)
                .obtenirPhoto(ObtenirPhotoRequete.newBuilder().setOffreId(offre.id()).build()));
        return new PhotoVue(r.getContenu().toByteArray(), r.getTypeMedia());
    }

    /** Construit la demande UNE fois, avec une clé de rejeu aléatoire : la renvoyer ne crée pas de doublon. */
    public DemandeReservation demande(OffreVue offre, String prenom, String nom) {
        return new DemandeReservation(offre.cleAgence(), ReserverRequete.newBuilder()
                .setIdDemande(UUID.randomUUID().toString())
                .setOffreId(offre.id())
                .setClient(Personne.newBuilder().setPrenom(prenom).setNom(nom))
                .build(), offre);
    }

    public ReservationVue reserver(DemandeReservation demande) {
        Agence agence = agence(demande.cleAgence);
        ReserverReponse r = appeler(agence, () -> stub(agence).reserver(demande.requete));
        return new ReservationVue(r.getReference(), vue(agence, r.getOffre()),
                r.getClient().getPrenom(), r.getClient().getNom());
    }

    // ------------------------------------------------------------------ commun

    private AgenceGrpc.AgenceBlockingStub stub(Agence agence) {
        return AgenceGrpc.newBlockingStub(agence.canal()).withDeadlineAfter(delaiAppelMs, TimeUnit.MILLISECONDS);
    }

    private Agence agence(String cle) {
        Agence a = agences.get(cle);
        if (a == null) {
            throw new EchecComparateur(Nature.INTROUVABLE, "aucune agence « " + cle + " »", null);
        }
        return a;
    }

    private static <T> T appeler(Agence agence, Supplier<T> appel) {
        try {
            return appel.get();
        } catch (StatusRuntimeException e) {
            throw traduire(agence, e);
        }
    }

    /** Le statut gRPC devient un échec dans le vocabulaire du comparateur. */
    static EchecComparateur traduire(Agence agence, Throwable t) {
        Status s = Status.fromThrowable(t);
        String detail = s.getDescription() == null ? s.getCode().toString() : s.getDescription();
        Nature nature = switch (s.getCode()) {
            case INVALID_ARGUMENT -> Nature.DEMANDE_INVALIDE;
            case NOT_FOUND -> Nature.INTROUVABLE;
            case FAILED_PRECONDITION -> Nature.CHAMBRE_PRISE;
            case ALREADY_EXISTS -> Nature.CLE_DEJA_UTILISEE;
            case PERMISSION_DENIED -> Nature.NON_AUTORISE;
            case UNAVAILABLE -> Nature.INDISPONIBLE;
            case DEADLINE_EXCEEDED -> Nature.DELAI_DEPASSE;
            default -> Nature.ERREUR_AGENCE;
        };
        if (nature == Nature.INDISPONIBLE && s.getDescription() != null && s.getDescription().startsWith("io exception")) {
            detail = "agence " + agence.nom() + " injoignable";
        } else if (nature == Nature.DELAI_DEPASSE && !detail.contains("rejouer")) {
            detail = "pas de réponse de " + agence.nom() + " dans le délai ; l'opération a pu avoir lieu";
        }
        return new EchecComparateur(nature, detail, t);
    }

    private static String cause(EchecHotel e) {
        return switch (e.getCause()) {
            case CAUSE_ECHEC_INJOIGNABLE -> "injoignable";
            case CAUSE_ECHEC_DELAI_DEPASSE -> "délai dépassé";
            case CAUSE_ECHEC_REFUS -> "refus";
            case CAUSE_ECHEC_ERREUR -> "erreur";
            default -> "inconnue";
        };
    }

    private static Date date(LocalDate d) {
        return Date.newBuilder().setYear(d.getYear()).setMonth(d.getMonthValue()).setDay(d.getDayOfMonth()).build();
    }

    private static LocalDate date(Date d) {
        return LocalDate.of(d.getYear(), d.getMonth(), d.getDay());
    }

    private static OffreVue vue(Agence agence, Offre o) {
        var a = o.getHotel().getAdresse();
        return new OffreVue(agence.nom(), agence.cle(), o.getId(), o.getHotel().getNom(), o.getHotel().getCategorie(),
                a.getVille(), a.getNumero() + " " + a.getRue() + ", " + a.getVille() + " (" + a.getPays() + ")",
                o.getTypeChambre(), o.getLits(), date(o.getSejour().getArrivee()), date(o.getSejour().getDepart()),
                o.getSejour().getPersonnes(), o.getNuits(), o.getPrixSejourCentimes());
    }
}
