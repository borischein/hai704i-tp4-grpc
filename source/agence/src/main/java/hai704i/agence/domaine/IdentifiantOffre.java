package hai704i.agence.domaine;

import java.util.Optional;

/**
 * L'identifiant d'une offre de l'agence : « &lt;clé de l'hôtel&gt;:&lt;identifiant donné par l'hôtel&gt; ».
 *
 * <p>Deux hôtels peuvent employer les mêmes identifiants ; préfixés par la clé de l'hôtel dans la
 * configuration de l'agence, ils restent distincts, et l'agence sait à quel hôtel transmettre.
 */
public final class IdentifiantOffre {

    private static final char SEPARATEUR = ':';

    public record Lu(String cleHotel, String idHotel) {
    }

    private IdentifiantOffre() {
    }

    public static String composer(String cleHotel, String idHotel) {
        return cleHotel + SEPARATEUR + idHotel;
    }

    /** Vide si l'identifiant n'a pas cette forme. */
    public static Optional<Lu> lire(String id) {
        int i = id == null ? -1 : id.indexOf(SEPARATEUR);
        if (i <= 0 || i == id.length() - 1) {
            return Optional.empty();
        }
        return Optional.of(new Lu(id.substring(0, i), id.substring(i + 1)));
    }
}
