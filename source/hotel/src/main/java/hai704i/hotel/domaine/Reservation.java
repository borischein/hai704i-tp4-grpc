package hai704i.hotel.domaine;

/**
 * Une réservation enregistrée.
 *
 * @param reference attribuée par l'hôtel à l'enregistrement (null avant)
 * @param idDemande clé d'idempotence choisie par l'agence : (agenceId, idDemande) est unique
 */
public record Reservation(String reference, String agenceId, String idDemande, String numeroChambre,
                          Sejour sejour, long prixCentimes, Personne client) {

    /** L'identifiant de l'offre réservée, pour reconnaître un rejeu. */
    public String offreId() {
        return IdentifiantOffre.composer(numeroChambre, sejour);
    }
}
