package hai704i.hotel.depot.jpa;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import hai704i.hotel.domaine.Personne;
import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import hai704i.hotel.service.ReservationDepot;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.context.annotation.Import;

/**
 * La réalisation JPA, sur une base H2 en mémoire propre au test : ce qui est écrit se relit,
 * la clé de rejeu est retrouvée, et le chevauchement de nuits est détecté par la requête.
 */
@DataJpaTest(properties = "hotel.code=TST")
@Import(ReservationDepotJpa.class)
class ReservationDepotJpaTest {

    @Autowired
    private ReservationDepot depot;

    @Test
    void ecrireRelireEtReconnaitreUnChevauchement() {
        Sejour s = new Sejour(LocalDate.of(2027, 1, 20), LocalDate.of(2027, 1, 23), 2);
        Reservation r = depot.enregistrer(new Reservation(null, "soleil", "cle-1", "102", s, 29700,
                new Personne("Lovelace", "Ada")));
        assertTrue(r.reference().matches("TST-\\d{5}"));
        assertEquals(r, depot.parCle("soleil", "cle-1").orElseThrow());
        assertTrue(depot.parCle("horizon", "cle-1").isEmpty());   // la clé est propre à chaque agence
        assertTrue(depot.chambreOccupee("102", new Sejour(LocalDate.of(2027, 1, 22), LocalDate.of(2027, 1, 24), 1)));
        assertFalse(depot.chambreOccupee("102", new Sejour(LocalDate.of(2027, 1, 23), LocalDate.of(2027, 1, 24), 1)));
        assertFalse(depot.chambreOccupee("101", s));
    }
}
