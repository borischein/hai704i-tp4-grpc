package hai704i.hotel.grpc;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.type.Date;
import hai704i.hotel.contrat.v1.ConsulterOffreRequete;
import hai704i.hotel.contrat.v1.HotelGrpc;
import hai704i.hotel.contrat.v1.ObtenirPhotoReponse;
import hai704i.hotel.contrat.v1.ObtenirPhotoRequete;
import hai704i.hotel.contrat.v1.Personne;
import hai704i.hotel.contrat.v1.RechercherOffresReponse;
import hai704i.hotel.contrat.v1.RechercherOffresRequete;
import hai704i.hotel.contrat.v1.ReserverReponse;
import hai704i.hotel.contrat.v1.ReserverRequete;
import hai704i.hotel.contrat.v1.Sejour;
import hai704i.hotel.service.DepotMemoire;
import hai704i.hotel.service.Jeu;
import io.grpc.ManagedChannel;
import io.grpc.Metadata;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.MetadataUtils;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * La couche gRPC de l'hôtel, appelée à travers un VRAI stub engendré, sur un canal en mémoire
 * (grpc-inprocess) : métadonnées, statuts, liste vide, photo, rejeu.
 */
class ServiceHotelGrpcTest {

    private Server serveur;
    private ManagedChannel canal;

    private final Sejour troisNuits = Sejour.newBuilder()
            .setArrivee(Date.newBuilder().setYear(2027).setMonth(1).setDay(20))
            .setDepart(Date.newBuilder().setYear(2027).setMonth(1).setDay(23))
            .setPersonnes(1).build();

    @BeforeEach
    void demarrer() throws Exception {
        String nom = InProcessServerBuilder.generateName();
        serveur = InProcessServerBuilder.forName(nom).directExecutor()
                .addService(ServerInterceptors.intercept(
                        new ServiceHotelGrpc(Jeu.service(new DepotMemoire()), Duration.ZERO), new IdentiteAgence()))
                .build().start();
        canal = InProcessChannelBuilder.forName(nom).directExecutor().build();
    }

    @AfterEach
    void arreter() throws Exception {
        canal.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
        serveur.shutdownNow().awaitTermination(1, TimeUnit.SECONDS);
    }

    private HotelGrpc.HotelBlockingStub stub(String agence, String secret) {
        Metadata entetes = new Metadata();
        if (agence != null) {
            entetes.put(IdentiteAgence.EN_TETE_ID, agence);
            entetes.put(IdentiteAgence.EN_TETE_SECRET, secret);
        }
        return HotelGrpc.newBlockingStub(canal)
                .withInterceptors(MetadataUtils.newAttachHeadersInterceptor(entetes))
                .withDeadlineAfter(2, TimeUnit.SECONDS);
    }

    private RechercherOffresReponse rechercher(HotelGrpc.HotelBlockingStub stub, Sejour sejour) {
        return stub.rechercherOffres(RechercherOffresRequete.newBuilder().setSejour(sejour).build());
    }

    @Test
    void sansIdentiteOuAvecUnFauxSecretLHotelRefuseEnUnauthenticated() {
        statut(Status.Code.UNAUTHENTICATED, () -> rechercher(stub(null, null), troisNuits));
        statut(Status.Code.UNAUTHENTICATED, () -> rechercher(stub("soleil", "faux"), troisNuits));
    }

    @Test
    void deuxAgencesVoientDeuxPrixEtLePrixDeBaseNeSortPas() {
        long soleil = rechercher(stub("soleil", "s-soleil"), troisNuits).getOffres(0).getPrixSejourCentimes();
        long horizon = rechercher(stub("horizon", "s-horizon"), troisNuits).getOffres(0).getPrixSejourCentimes();
        assertEquals(18900, soleil);
        assertEquals(22050, horizon);
    }

    @Test
    void uneRechercheSansResultatSeTermineParOkAvecUneListeVide() {
        RechercherOffresReponse r = rechercher(stub("soleil", "s-soleil"), troisNuits.toBuilder().setPersonnes(3).build());
        assertEquals(0, r.getOffresCount());
        assertEquals("Hôtel d'essai", r.getHotel().getNom());
    }

    @Test
    void uneDemandeMalFormeeEstInvalidArgumentEtUneOffreInconnueNotFound() {
        statut(Status.Code.INVALID_ARGUMENT, () -> stub("soleil", "s-soleil")
                .rechercherOffres(RechercherOffresRequete.getDefaultInstance()));
        statut(Status.Code.INVALID_ARGUMENT, () -> rechercher(stub("soleil", "s-soleil"),
                troisNuits.toBuilder().setDepart(Date.newBuilder().setYear(2027).setMonth(13).setDay(1)).build()));
        statut(Status.Code.NOT_FOUND, () -> stub("soleil", "s-soleil")
                .consulterOffre(ConsulterOffreRequete.newBuilder().setOffreId("O-999-20270120-20270123-1").build()));
    }

    @Test
    void laPhotoArriveEnOctetsTypes() {
        String offre = rechercher(stub("soleil", "s-soleil"), troisNuits).getOffres(0).getId();
        ObtenirPhotoReponse photo = stub("soleil", "s-soleil")
                .obtenirPhoto(ObtenirPhotoRequete.newBuilder().setOffreId(offre).build());
        assertArrayEquals(Jeu.OCTETS_PHOTO, photo.getContenu().toByteArray());
        assertEquals("image/jpeg", photo.getTypeMedia());
    }

    @Test
    void rejouerUneReservationRendLaMemeReferencePuisLaChambreEstPrise() {
        HotelGrpc.HotelBlockingStub soleil = stub("soleil", "s-soleil");
        String offre = rechercher(soleil, troisNuits).getOffres(0).getId();
        ReserverRequete demande = ReserverRequete.newBuilder().setIdDemande("cle-42").setOffreId(offre)
                .setClient(Personne.newBuilder().setNom("Lovelace").setPrenom("Ada")).build();
        ReserverReponse premiere = soleil.reserver(demande);
        ReserverReponse rejeu = soleil.reserver(demande);
        assertEquals(premiere.getReference(), rejeu.getReference());
        assertTrue(premiere.getReference().startsWith("TST-"));
        statut(Status.Code.FAILED_PRECONDITION, () -> soleil.reserver(demande.toBuilder().setIdDemande("cle-43").build()));
        assertFalse(rechercher(soleil, troisNuits).getOffresList().stream().anyMatch(o -> o.getId().equals(offre)));
    }

    @Test
    void uneAgenceConnueMaisNonAutoriseeEstPermissionDenied() {
        HotelGrpc.HotelBlockingStub horizon = stub("horizon", "s-horizon");
        String offre = rechercher(horizon, troisNuits).getOffres(0).getId();
        statut(Status.Code.PERMISSION_DENIED, () -> horizon.reserver(ReserverRequete.newBuilder()
                .setIdDemande("cle-h").setOffreId(offre)
                .setClient(Personne.newBuilder().setNom("Turing").setPrenom("Alan")).build()));
    }

    private static void statut(Status.Code attendu, Executable appel) {
        assertEquals(attendu, assertThrows(StatusRuntimeException.class, appel).getStatus().getCode());
    }
}
