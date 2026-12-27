package hai704i.hotel.domaine;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * L'identifiant d'une offre : « O-102-20270115-20270118-2 » (chambre, arrivée, départ, personnes).
 *
 * <p>Opaque pour l'agence. Il porte tout ce qui définit l'offre, donc l'hôtel la retrouve
 * sans rien stocker, y compris après un redémarrage.
 */
public final class IdentifiantOffre {

    private static final Pattern FORME = Pattern.compile("O-([A-Za-z0-9]{1,10})-(\\d{8})-(\\d{8})-(\\d{1,3})");
    private static final DateTimeFormatter COMPACT = DateTimeFormatter.BASIC_ISO_DATE;

    /** Ce qu'un identifiant désigne. */
    public record Lu(String numeroChambre, Sejour sejour) {
    }

    private IdentifiantOffre() {
    }

    public static String composer(String numeroChambre, Sejour s) {
        return "O-" + numeroChambre + "-" + s.arrivee().format(COMPACT) + "-" + s.depart().format(COMPACT)
                + "-" + s.personnes();
    }

    /** Vide si l'identifiant n'a pas cette forme : il ne désigne aucune offre. */
    public static Optional<Lu> lire(String id) {
        Matcher m = FORME.matcher(id == null ? "" : id);
        if (!m.matches()) {
            return Optional.empty();
        }
        try {
            LocalDate arrivee = LocalDate.parse(m.group(2), COMPACT);
            LocalDate depart = LocalDate.parse(m.group(3), COMPACT);
            return Optional.of(new Lu(m.group(1), new Sejour(arrivee, depart, Integer.parseInt(m.group(4)))));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
