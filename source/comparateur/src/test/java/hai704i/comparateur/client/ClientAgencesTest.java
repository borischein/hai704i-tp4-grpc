package hai704i.comparateur.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.type.Date;
import hai704i.agence.contrat.v1.AgenceGrpc;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.EchecHotel;
import hai704i.agence.contrat.v1.EvenementRecherche;
import hai704i.agence.contrat.v1.InfosHotel;
import hai704i.agence.contrat.v1.Offre;
import hai704i.agence.contrat.v1.RechercherOffresRequete;
import hai704i.agence.contrat.v1.ReserverReponse;
import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.comparateur.modele.Vues.OffreVue;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.Status;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * La couche client du comparateur face à une fausse agence en mémoire, et à une agence absente :
 * flux, échecs nommés, traduction des statuts, annulation vue par l'agence.
 */
class ClientAgencesTest {

    private Server serveur;
    private final List<ManagedChannel> canaux = new ArrayList<>();
    private final CountDownLatch annulationVue = new CountDownLatch(1);
    private ClientAgences client;

    /** Une fausse agence : une offre, un hôtel en échec, puis (si on la laisse faire) un flux sans fin. */
    private final class FausseAgence extends AgenceGrpc.AgenceImplBase {
        @Override
        public void rechercherOffres(RechercherOffresRequete r, StreamObserver<EvenementRecherche> reponse) {
            ServerCallStreamObserver<EvenementRecherche> flux = (ServerCallStreamObserver<EvenementRecherche>) reponse;
            flux.setOnCancelHandler(annulationVue::countDown);
            flux.onNext(EvenementRecherche.newBuilder().setOffre(offre("peyrou:O-1", 18900)).build());
            flux.onNext(EvenementRecherche.newBuilder().setEchec(EchecHotel.newBuilder().setHotel("Hôtel lent")
                    .setCause(CauseEchec.CAUSE_ECHEC_DELAI_DEPASSE).setDetail("pas de réponse")).build());
            if (r.getSejour().getPersonnes() == 1) {
                flux.onCompleted();
            }
            // sinon : le flux reste ouvert, jusqu'à l'annulation par le client
        }

        @Override
        public void reserver(ReserverRequete r, StreamObserver<ReserverReponse> reponse) {
            reponse.onError(Status.FAILED_PRECONDITION.withDescription("chambre déjà réservée").asRuntimeException());
        }
    }

    @BeforeEach
    void demarrer() throws Exception {
        String nom = InProcessServerBuilder.generateName();
        serveur = InProcessServerBuilder.forName(nom).addService(new FausseAgence()).build().start();
        client = new ClientAgences(List.of(
                new ClientAgences.Agence("soleil", "Voyages Soleil", canal(nom)),
                new ClientAgences.Agence("absente", "Agence absente", canal(InProcessServerBuilder.generateName()))),
                2000, 2000);
    }

    @AfterEach
    void arreter() throws Exception {
        for (ManagedChannel c : canaux) {
            c.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        }
        serveur.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
    }

    private ManagedChannel canal(String nom) {
        ManagedChannel c = InProcessChannelBuilder.forName(nom).build();
        canaux.add(c);
        return c;
    }

    private static Offre offre(String id, long prix) {
        Date d1 = Date.newBuilder().setYear(2027).setMonth(1).setDay(20).build();
        Date d2 = Date.newBuilder().setYear(2027).setMonth(1).setDay(23).build();
        return Offre.newBuilder().setId(id).setHotel(InfosHotel.newBuilder().setNom("Hôtel du Peyrou").setCategorie(4))
                .setTypeChambre("Simple").setLits(1).setSejour(Sejour.newBuilder().setArrivee(d1).setDepart(d2).setPersonnes(1))
                .setNuits(3).setPrixSejourCentimes(prix).build();
    }

    /** Un écouteur qui note tout ce qu'il reçoit. */
    private static final class Releve implements EcouteurRecherche {
        final List<String> evenements = new ArrayList<>();
        final List<OffreVue> offres = new ArrayList<>();

        public void offre(OffreVue o) {
            offres.add(o);
            evenements.add("offre " + o.id());
        }

        public void echecHotel(String agence, String hotel, String cause, String detail) {
            evenements.add("échec " + hotel + " " + cause);
        }

        public void echecAgence(String agence, EchecComparateur e) {
            evenements.add("agence " + agence + " " + e.nature());
        }

        public void finAgence(String agence, boolean annulee) {
            evenements.add("fin " + agence + (annulee ? " annulée" : ""));
        }
    }

    @Test
    void uneAgenceAbsenteNEmpechePasDeRecevoirLesAutres() throws Exception {
        Releve releve = new Releve();
        ClientAgences.Recherche r = client.rechercher(LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 23), 1, null, releve);
        assertTrue(r.attendre(3000));
        assertTrue(releve.evenements.contains("offre peyrou:O-1"));
        assertTrue(releve.evenements.contains("échec Hôtel lent délai dépassé"));
        assertTrue(releve.evenements.contains("fin Voyages Soleil"));
        assertTrue(releve.evenements.contains("agence Agence absente INDISPONIBLE"));
        assertEquals("189,00 EUR", releve.offres.get(0).prix());
    }

    @Test
    void annulerLaRecherchePrevientLAgence() throws Exception {
        Releve releve = new Releve();
        ClientAgences.Recherche r = client.rechercher(LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 23), 2, null, releve);
        Thread.sleep(200);   // laisse arriver les premiers messages (test seulement)
        r.annuler();
        assertTrue(annulationVue.await(2, TimeUnit.SECONDS), "l'agence doit voir l'annulation");
        assertTrue(r.attendre(3000));
        assertTrue(releve.evenements.contains("fin Voyages Soleil annulée"));
    }

    @Test
    void unStatutDevientUneNatureDuComparateur() {
        Releve releve = new Releve();
        OffreVue o = new OffreVue("Voyages Soleil", "soleil", "peyrou:O-1", "Hôtel du Peyrou", 4, "Montpellier", "",
                "Simple", 1, LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 23), 1, 3, 18900);
        EchecComparateur e = assertThrows(EchecComparateur.class,
                () -> client.reserver(client.demande(o, "Ada", "Lovelace")));
        assertEquals(EchecComparateur.Nature.CHAMBRE_PRISE, e.nature());
        assertTrue(releve.evenements.isEmpty());
    }
}
