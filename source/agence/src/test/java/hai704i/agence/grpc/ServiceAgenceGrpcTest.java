package hai704i.agence.grpc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.type.Date;
import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.Personne;
import hai704i.agence.contrat.v1.RechercherOffresRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.agence.hotels.ClientHotelGrpc;
import hai704i.agence.service.ServiceAgence;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.InfosHotel;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.RechercherOffresReponse;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.StreamObserver;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * L'agence entière en mémoire : de faux hôtels (un rapide, un lent, un absent) derrière de vrais
 * canaux in-process, l'agence appelée par un vrai stub. Vérifie le flux, l'ordre, les échecs
 * nommés, la transmission de la clé de rejeu et des métadonnées d'identité.
 */
class ServiceAgenceGrpcTest {

    private final List<Server> serveurs = new ArrayList<>();
    private final List<ManagedChannel> canaux = new ArrayList<>();
    private final List<String> identitesRecues = new CopyOnWriteArrayList<>();
    private final List<String> clesRecues = new CopyOnWriteArrayList<>();
    private AgenceGrpc.AgenceBlockingStub agence;

    /** Un faux hôtel : une offre par appel après une pause, ou un statut d'échec pour Reserver. */
    private final class FauxHotel extends HotelGrpc.HotelImplBase {
        private final String nom;
        private final long pauseMs;

        FauxHotel(String nom, long pauseMs) {
            this.nom = nom;
            this.pauseMs = pauseMs;
        }

        @Override
        public void rechercherOffres(hai704i.hotel.contrat.v1.RechercherOffresRequete r,
                                     StreamObserver<RechercherOffresReponse> reponse) {
            dormir(pauseMs);
            reponse.onNext(RechercherOffresReponse.newBuilder()
                    .setHotel(InfosHotel.newBuilder().setNom(nom).setCategorie(3))
                    .addOffres(Offre.newBuilder().setId("O-1").setTypeChambre("Double").setLits(2)
                            .setSejour(r.getSejour()).setNuits(3).setPrixSejourCentimes(30000))
                    .build());
            reponse.onCompleted();
        }

        @Override
        public void reserver(hai704i.hotel.contrat.v1.ReserverRequete r,
                             StreamObserver<hai704i.hotel.contrat.v1.ReserverReponse> reponse) {
            clesRecues.add(r.getIdDemande());
            if (r.getOffreId().equals("O-prise")) {
                reponse.onError(Status.FAILED_PRECONDITION.withDescription("chambre déjà réservée").asRuntimeException());
                return;
            }
            reponse.onNext(hai704i.hotel.contrat.v1.ReserverReponse.newBuilder().setReference("REF-1")
                    .setHotel(InfosHotel.newBuilder().setNom(nom))
                    .setOffre(Offre.newBuilder().setId(r.getOffreId())
                            .setSejour(hai704i.hotel.contrat.v1.Sejour.newBuilder()
                                    .setArrivee(date(2027, 1, 20)).setDepart(date(2027, 1, 23))))
                    .setClient(r.getClient()).build());
            reponse.onCompleted();
        }
    }

    /** Relève l'identité que l'agence présente à l'hôtel. */
    private final ServerInterceptor releveIdentite = new ServerInterceptor() {
        @Override
        public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> appel, Metadata entetes,
                                                           ServerCallHandler<Q, R> suite) {
            identitesRecues.add(entetes.get(Metadata.Key.of("x-agence-id", Metadata.ASCII_STRING_MARSHALLER)));
            return suite.startCall(appel, entetes);
        }
    };

    @BeforeEach
    void demarrer() throws Exception {
        ClientHotelGrpc rapide = client("rapide", new FauxHotel("Hôtel rapide", 0));
        ClientHotelGrpc lent = client("lent", new FauxHotel("Hôtel lent", 200));
        ClientHotelGrpc absent = new ClientHotelGrpc("absent", "Hôtel absent",
                canal(InProcessServerBuilder.generateName()), "soleil", "s", Duration.ofMillis(1000));
        ServiceAgence service = new ServiceAgence(List.of(lent, absent, rapide),
                Clock.fixed(LocalDate.of(2027, 1, 1).atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
        String nom = InProcessServerBuilder.generateName();
        serveurs.add(InProcessServerBuilder.forName(nom).addService(new ServiceAgenceGrpc(service)).build().start());
        agence = AgenceGrpc.newBlockingStub(canal(nom)).withDeadlineAfter(5, TimeUnit.SECONDS);
    }

    @AfterEach
    void arreter() throws Exception {
        for (ManagedChannel c : canaux) {
            c.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        }
        for (Server s : serveurs) {
            s.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        }
    }

    private ClientHotelGrpc client(String cle, FauxHotel hotel) throws Exception {
        String nom = InProcessServerBuilder.generateName();
        serveurs.add(InProcessServerBuilder.forName(nom)
                .addService(ServerInterceptors.intercept(hotel, releveIdentite)).build().start());
        return new ClientHotelGrpc(cle, hotel.nom, canal(nom), "soleil", "s-" + cle, Duration.ofMillis(1000));
    }

    private ManagedChannel canal(String nom) {
        ManagedChannel c = InProcessChannelBuilder.forName(nom).build();
        canaux.add(c);
        return c;
    }

    private static Date date(int a, int m, int j) {
        return Date.newBuilder().setYear(a).setMonth(m).setDay(j).build();
    }

    private static RechercherOffresRequete recherche() {
        return RechercherOffresRequete.newBuilder().setSejour(Sejour.newBuilder()
                .setArrivee(date(2027, 1, 20)).setDepart(date(2027, 1, 23)).setPersonnes(2)).build();
    }

    @Test
    void lesOffresArriventAuFilDesReponsesEtLesEchecsSontNommes() {
        List<EvenementRecherche> evenements = new ArrayList<>();
        agence.rechercherOffres(recherche()).forEachRemaining(evenements::add);

        assertEquals(3, evenements.size());   // deux offres, un échec, puis OK
        // l'hôtel absent échoue et le rapide répond avant le lent, quel que soit l'ordre de configuration
        assertEquals("rapide:O-1", evenements.stream().filter(EvenementRecherche::hasOffre)
                .findFirst().orElseThrow().getOffre().getId());
        assertEquals("lent:O-1", evenements.get(2).getOffre().getId());
        EvenementRecherche echec = evenements.stream().filter(EvenementRecherche::hasEchec).findFirst().orElseThrow();
        assertEquals("Hôtel absent", echec.getEchec().getHotel());
        assertEquals(CauseEchec.CAUSE_ECHEC_INJOIGNABLE, echec.getEchec().getCause());
        assertTrue(identitesRecues.stream().allMatch("soleil"::equals));
    }

    @Test
    void uneDemandeIncoherenteEstRefuseeSansAppelerLesHotels() {
        RechercherOffresRequete r = recherche().toBuilder()
                .setSejour(recherche().getSejour().toBuilder().setDepart(date(2027, 1, 19))).build();
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> agence.rechercherOffres(r).forEachRemaining(x -> { }));
        assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
        assertTrue(identitesRecues.isEmpty());
    }

    @Test
    void laCleDeRejeuEstTransmiseTelleQuelleEtLesRefusTraduits() {
        ReserverRequete demande = ReserverRequete.newBuilder().setIdDemande("cle-du-comparateur")
                .setOffreId("rapide:O-1").setClient(Personne.newBuilder().setNom("Lovelace").setPrenom("Ada")).build();
        ReserverReponse r = agence.reserver(demande);
        assertEquals("REF-1", r.getReference());
        assertEquals("rapide:O-1", r.getOffre().getId());
        assertEquals(List.of("cle-du-comparateur"), clesRecues);

        StatusRuntimeException prise = assertThrows(StatusRuntimeException.class,
                () -> agence.reserver(demande.toBuilder().setOffreId("rapide:O-prise").build()));
        assertEquals(Status.Code.FAILED_PRECONDITION, prise.getStatus().getCode());
        StatusRuntimeException inconnue = assertThrows(StatusRuntimeException.class,
                () -> agence.reserver(demande.toBuilder().setOffreId("ailleurs:O-1").build()));
        assertEquals(Status.Code.NOT_FOUND, inconnue.getStatus().getCode());
        StatusRuntimeException absent = assertThrows(StatusRuntimeException.class,
                () -> agence.reserver(demande.toBuilder().setOffreId("absent:O-1").build()));
        assertEquals(Status.Code.UNAVAILABLE, absent.getStatus().getCode());
    }

    private static void dormir(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
