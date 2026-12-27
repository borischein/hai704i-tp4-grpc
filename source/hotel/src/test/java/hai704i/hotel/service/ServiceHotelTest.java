package hai704i.hotel.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.hotel.domaine.Offre;
import hai704i.hotel.domaine.Personne;
import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/** Les règles de l'hôtel, avec un dépôt en mémoire : sans Spring, sans base, sans réseau. */
class ServiceHotelTest {

    private final DepotMemoire depot = new DepotMemoire();
    private final ServiceHotel service = Jeu.service(depot);
    private final Sejour troisNuits = new Sejour(LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 23), 1);

    @Test
    void lePrixDependDuTarifDeLAgence() {
        Offre pourSoleil = service.rechercher(Jeu.SOLEIL, troisNuits, null).get(0);
        Offre pourHorizon = service.rechercher(Jeu.HORIZON, troisNuits, null).get(0);
        assertEquals(18900, pourSoleil.prixCentimes());   // 70,00 x 3 x 90 %
        assertEquals(22050, pourHorizon.prixCentimes());  // 70,00 x 3 x 105 %
        assertEquals(pourSoleil.id(), pourHorizon.id());   // la même chambre, deux prix
    }

    @Test
    void aucuneOffreNEstPasUneErreur() {
        List<Offre> offres = service.rechercher(Jeu.SOLEIL,
                new Sejour(troisNuits.arrivee(), troisNuits.depart(), 3), null);
        assertTrue(offres.isEmpty());
    }

    @Test
    void lePrixMaximalAbsentNEstPasZero() {
        assertEquals(2, service.rechercher(Jeu.SOLEIL, troisNuits, null).size());
        assertEquals(0, service.rechercher(Jeu.SOLEIL, troisNuits, 0L).size());
        assertEquals(1, service.rechercher(Jeu.SOLEIL, troisNuits, 20000L).size());
    }

    @Test
    void unSejourIncoherentEstUneDemandeInvalide() {
        refus(RefusHotel.Nature.DEMANDE_INVALIDE, () -> service.rechercher(Jeu.SOLEIL,
                new Sejour(LocalDate.of(2027, 1, 23), LocalDate.of(2027, 1, 20), 1), null));
        refus(RefusHotel.Nature.DEMANDE_INVALIDE, () -> service.rechercher(Jeu.SOLEIL,
                new Sejour(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 3), 1), null));
        refus(RefusHotel.Nature.DEMANDE_INVALIDE, () -> service.rechercher(Jeu.SOLEIL,
                new Sejour(troisNuits.arrivee(), troisNuits.depart(), 0), null));
    }

    @Test
    void uneAgenceInconnueOuAuSecretFauxEstRefusee() {
        refus(RefusHotel.Nature.AGENCE_NON_RECONNUE, () -> service.identifier("soleil", "faux"));
        refus(RefusHotel.Nature.AGENCE_NON_RECONNUE, () -> service.identifier("inconnue", "s-soleil"));
        refus(RefusHotel.Nature.AGENCE_NON_RECONNUE, () -> service.identifier(null, null));
        assertEquals(Jeu.SOLEIL, service.identifier("soleil", "s-soleil"));
    }

    @Test
    void rejouerLaMemeDemandeRendLaMemeReservation() {
        String offre = service.rechercher(Jeu.SOLEIL, troisNuits, null).get(0).id();
        Personne ada = new Personne("Lovelace", "Ada");
        Reservation premiere = service.reserver(Jeu.SOLEIL, "cle-1", offre, ada);
        Reservation rejeu = service.reserver(Jeu.SOLEIL, "cle-1", offre, ada);
        assertEquals(premiere.reference(), rejeu.reference());
        assertEquals(1, depot.compter());
    }

    @Test
    void uneChambrePriseEstRefuseeEtNeSOffrePlus() {
        String offre = service.rechercher(Jeu.SOLEIL, troisNuits, null).get(0).id();
        service.reserver(Jeu.SOLEIL, "cle-1", offre, new Personne("Lovelace", "Ada"));
        refus(RefusHotel.Nature.CHAMBRE_PRISE, () ->
                service.reserver(Jeu.SOLEIL, "cle-2", offre, new Personne("Hopper", "Grace")));
        Sejour chevauchant = new Sejour(LocalDate.of(2027, 1, 22), LocalDate.of(2027, 1, 25), 1);
        assertTrue(service.rechercher(Jeu.SOLEIL, chevauchant, null).stream()
                .noneMatch(o -> o.chambre().numero().equals("101")));
        Sejour apres = new Sejour(LocalDate.of(2027, 1, 23), LocalDate.of(2027, 1, 25), 1);
        assertEquals(2, service.rechercher(Jeu.SOLEIL, apres, null).size());   // départ exclu
    }

    @Test
    void uneCleReutiliseePourUneAutreOffreEstRefusee() {
        List<Offre> offres = service.rechercher(Jeu.SOLEIL, troisNuits, null);
        service.reserver(Jeu.SOLEIL, "cle-1", offres.get(0).id(), new Personne("Lovelace", "Ada"));
        refus(RefusHotel.Nature.CLE_DEJA_UTILISEE, () ->
                service.reserver(Jeu.SOLEIL, "cle-1", offres.get(1).id(), new Personne("Lovelace", "Ada")));
    }

    @Test
    void uneOffreInconnueEtUneAgenceNonAutoriseeSontDistinguees() {
        refus(RefusHotel.Nature.INTROUVABLE, () -> service.consulter(Jeu.SOLEIL, "O-999-20270120-20270123-1"));
        refus(RefusHotel.Nature.INTROUVABLE, () -> service.consulter(Jeu.SOLEIL, "n'importe quoi"));
        String offre = service.rechercher(Jeu.HORIZON, troisNuits, null).get(0).id();
        refus(RefusHotel.Nature.OPERATION_INTERDITE, () ->
                service.reserver(Jeu.HORIZON, "cle-h", offre, new Personne("Turing", "Alan")));
    }

    @Test
    void unNombreDePersonnesSuperieurAuxLitsEstUneDemandeInvalide() {
        refus(RefusHotel.Nature.DEMANDE_INVALIDE, () ->
                service.reserver(Jeu.SOLEIL, "cle-x", "O-101-20270120-20270123-2", new Personne("Turing", "Alan")));
    }

    private static void refus(RefusHotel.Nature attendue, Executable appel) {
        assertEquals(attendue, assertThrows(RefusHotel.class, appel).nature());
    }
}
