package hai704i.agence.domaine;

/**
 * Un appel à un hôtel qui n'a pas abouti, dans le vocabulaire de l'agence.
 * Distingue les REFUS de l'hôtel (la demande ou l'agence est en cause) des PANNES (l'hôtel l'est).
 */
public class ErreurHotel extends RuntimeException {

    public enum Nature {
        // ---- refus : l'hôtel a répondu non
        DEMANDE_INVALIDE(false),
        INTROUVABLE(false),
        CHAMBRE_PRISE(false),
        CLE_DEJA_UTILISEE(false),
        /** l'hôtel ne reconnaît pas l'agence (identité ou secret) : configuration de l'agence à corriger */
        AGENCE_REFUSEE(false),
        /** l'hôtel reconnaît l'agence mais ne lui permet pas l'opération */
        OPERATION_INTERDITE(false),
        // ---- pannes : l'hôtel n'a pas répondu, ou mal
        /** aucune connexion possible : hôtel arrêté, mauvais port */
        INJOIGNABLE(true),
        /** pas de réponse dans le délai : on ne sait pas ce que l'hôtel a fait */
        DELAI_DEPASSE(true),
        /** l'appel a été annulé (le comparateur est parti) */
        ANNULE(true),
        /** erreur de l'hôtel, ou statut imprévu */
        ERREUR_HOTEL(true);

        public final boolean panne;

        Nature(boolean panne) {
            this.panne = panne;
        }
    }

    private final Nature nature;
    private final String hotel;

    public ErreurHotel(Nature nature, String hotel, String detail, Throwable cause) {
        super(detail, cause);
        this.nature = nature;
        this.hotel = hotel;
    }

    public Nature nature() {
        return nature;
    }

    public String hotel() {
        return hotel;
    }
}
