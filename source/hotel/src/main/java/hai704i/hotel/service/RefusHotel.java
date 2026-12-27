package hai704i.hotel.service;

/**
 * Un refus du métier de l'hôtel. Le service ne connaît pas gRPC : il dit POURQUOI il refuse ;
 * c'est la couche gRPC qui choisit le statut (voir ServiceHotelGrpc.versStatut).
 */
public class RefusHotel extends RuntimeException {

    public enum Nature {
        /** la demande est mal formée : la corriger (INVALID_ARGUMENT) */
        DEMANDE_INVALIDE,
        /** l'offre (ou la chambre, ou sa photo) n'existe pas (NOT_FOUND) */
        INTROUVABLE,
        /** la chambre est déjà réservée pour au moins une de ces nuits (FAILED_PRECONDITION) */
        CHAMBRE_PRISE,
        /** cette clé d'idempotence a déjà servi à cette agence pour une AUTRE offre (ALREADY_EXISTS) */
        CLE_DEJA_UTILISEE,
        /** identité absente, agence inconnue ou secret faux (UNAUTHENTICATED) */
        AGENCE_NON_RECONNUE,
        /** agence connue, mais cette opération ne lui est pas permise (PERMISSION_DENIED) */
        OPERATION_INTERDITE
    }

    private final Nature nature;

    public RefusHotel(Nature nature, String message) {
        super(message);
        this.nature = nature;
    }

    public Nature nature() {
        return nature;
    }
}
