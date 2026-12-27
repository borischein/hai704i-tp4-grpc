package hai704i.hotel.service;

import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Un dépôt en mémoire : les règles se testent sans Spring, sans base et sans réseau. */
public class DepotMemoire implements ReservationDepot {

    private final List<Reservation> reservations = new ArrayList<>();

    @Override
    public Optional<Reservation> parCle(String agenceId, String idDemande) {
        return reservations.stream()
                .filter(r -> r.agenceId().equals(agenceId) && r.idDemande().equals(idDemande))
                .findFirst();
    }

    @Override
    public boolean chambreOccupee(String numeroChambre, Sejour s) {
        return reservations.stream().anyMatch(r -> r.numeroChambre().equals(numeroChambre)
                && s.chevauche(r.sejour().arrivee(), r.sejour().depart()));
    }

    @Override
    public Reservation enregistrer(Reservation r) {
        Reservation avecReference = new Reservation(String.format("TST-%05d", reservations.size() + 1),
                r.agenceId(), r.idDemande(), r.numeroChambre(), r.sejour(), r.prixCentimes(), r.client());
        reservations.add(avecReference);
        return avecReference;
    }

    @Override
    public long compter() {
        return reservations.size();
    }
}
