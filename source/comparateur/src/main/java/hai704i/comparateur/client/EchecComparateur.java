package hai704i.comparateur.client;

/**
 * Un échec d'appel à une agence, dans le vocabulaire du comparateur.
 * La console choisit quoi afficher selon la nature, sans connaître les codes de statut gRPC.
 */
public class EchecComparateur extends RuntimeException {

    public enum Nature {
        /** la demande est à corriger (INVALID_ARGUMENT) */
        DEMANDE_INVALIDE(false),
        /** l'offre n'existe pas ou plus (NOT_FOUND) */
        INTROUVABLE(false),
        /** la chambre est déjà prise pour ces nuits (FAILED_PRECONDITION) */
        CHAMBRE_PRISE(false),
        /** clé de réservation déjà employée pour une autre offre (ALREADY_EXISTS) */
        CLE_DEJA_UTILISEE(false),
        /** l'agence n'a pas le droit de réserver cet hôtel (PERMISSION_DENIED) */
        NON_AUTORISE(false),
        /** l'agence (ou l'hôtel derrière elle) ne répond pas (UNAVAILABLE) */
        INDISPONIBLE(true),
        /** pas de réponse dans le délai : on ne sait pas ce qui a été fait (DEADLINE_EXCEEDED) */
        DELAI_DEPASSE(true),
        /** erreur de l'agence, ou statut imprévu */
        ERREUR_AGENCE(true);

        /** vrai pour une panne, faux pour un refus */
        public final boolean panne;

        Nature(boolean panne) {
            this.panne = panne;
        }
    }

    private final Nature nature;

    public EchecComparateur(Nature nature, String message, Throwable cause) {
        super(message, cause);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }
}
