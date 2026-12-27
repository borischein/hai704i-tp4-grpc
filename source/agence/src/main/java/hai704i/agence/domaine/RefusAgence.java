package hai704i.agence.domaine;

/** Un refus de l'agence elle-même, avant tout appel à un hôtel. */
public class RefusAgence extends RuntimeException {

    public enum Nature {
        /** la demande du comparateur est mal formée (INVALID_ARGUMENT) */
        DEMANDE_INVALIDE,
        /** l'offre ne désigne aucun hôtel connu de l'agence (NOT_FOUND) */
        INTROUVABLE
    }

    private final Nature nature;

    public RefusAgence(Nature nature, String message) {
        super(message);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }
}
