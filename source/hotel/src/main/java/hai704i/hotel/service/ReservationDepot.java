package hai704i.hotel.service;

import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import java.util.Optional;

/**
 * La frontière de persistance des réservations, exprimée avec les types du métier.
 * La réalisation (JPA/H2) peut changer sans que le service ni la couche gRPC ne changent.
 */
public interface ReservationDepot {

    /** La réservation déjà faite par cette agence sous cette clé d'idempotence, s'il y en a une. */
    Optional<Reservation> parCle(String agenceId, String idDemande);

    /** Vrai si la chambre est réservée pour au moins une nuit de ce séjour. */
    boolean chambreOccupee(String numeroChambre, Sejour sejour);

    /** Enregistre une réservation (référence nulle) et la rend avec sa référence. */
    Reservation enregistrer(Reservation sansReference);

    long compter();
}
