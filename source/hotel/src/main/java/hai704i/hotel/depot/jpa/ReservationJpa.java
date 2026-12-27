package hai704i.hotel.depot.jpa;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** Le dépôt Spring Data : Spring en écrit la réalisation à partir des noms de méthodes. */
interface ReservationJpa extends JpaRepository<ReservationEntite, Long> {

    Optional<ReservationEntite> findByAgenceIdAndIdDemande(String agenceId, String idDemande);

    /** Une réservation existante [a, d[ chevauche [arrivee, depart[ si a < depart et d > arrivee. */
    boolean existsByChambreAndArriveeBeforeAndDepartAfter(String chambre, LocalDate depart, LocalDate arrivee);
}
