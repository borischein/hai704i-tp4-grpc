package hai704i.hotel.depot.jpa;

import hai704i.hotel.domaine.Personne;
import hai704i.hotel.domaine.Reservation;
import hai704i.hotel.domaine.Sejour;
import hai704i.hotel.service.ReservationDepot;
import java.time.Instant;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * La réalisation JPA/H2 de la frontière de persistance : le seul endroit où une entité
 * devient un objet du métier, et inversement.
 */
@Repository
@Transactional
public class ReservationDepotJpa implements ReservationDepot {

    private final ReservationJpa jpa;
    private final String code;

    ReservationDepotJpa(ReservationJpa jpa, @Value("${hotel.code:HOT}") String code) {
        this.jpa = jpa;
        this.code = code;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Reservation> parCle(String agenceId, String idDemande) {
        return jpa.findByAgenceIdAndIdDemande(agenceId, idDemande).map(ReservationDepotJpa::versMetier);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean chambreOccupee(String numeroChambre, Sejour s) {
        return jpa.existsByChambreAndArriveeBeforeAndDepartAfter(numeroChambre, s.depart(), s.arrivee());
    }

    @Override
    public Reservation enregistrer(Reservation r) {
        ReservationEntite ligne = jpa.save(new ReservationEntite(r.agenceId(), r.idDemande(), r.numeroChambre(),
                r.sejour().arrivee(), r.sejour().depart(), r.sejour().personnes(), r.prixCentimes(),
                r.client().nom(), r.client().prenom(), Instant.now()));
        // le numéro technique n'existe qu'après l'insertion : la référence en dérive
        ligne.attribuerReference(String.format("%s-%05d", code, ligne.getNumero()));
        return versMetier(ligne);
    }

    @Override
    @Transactional(readOnly = true)
    public long compter() {
        return jpa.count();
    }

    private static Reservation versMetier(ReservationEntite l) {
        return new Reservation(l.getReference(), l.getAgenceId(), l.getIdDemande(), l.getChambre(),
                new Sejour(l.getArrivee(), l.getDepart(), l.getPersonnes()), l.getPrixCentimes(),
                new Personne(l.getNomClient(), l.getPrenomClient()));
    }
}
