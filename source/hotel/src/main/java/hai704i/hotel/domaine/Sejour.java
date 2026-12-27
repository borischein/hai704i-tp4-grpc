package hai704i.hotel.domaine;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Un séjour : des dates CIVILES (pas des instants) et un nombre de personnes.
 * Le départ est exclu : du 20 au 23, trois nuits.
 */
public record Sejour(LocalDate arrivee, LocalDate depart, int personnes) {

    public int nuits() {
        return (int) ChronoUnit.DAYS.between(arrivee, depart);
    }

    /** Deux séjours se chevauchent s'ils ont au moins une nuit en commun. */
    public boolean chevauche(LocalDate autreArrivee, LocalDate autreDepart) {
        return arrivee.isBefore(autreDepart) && autreArrivee.isBefore(depart);
    }
}
