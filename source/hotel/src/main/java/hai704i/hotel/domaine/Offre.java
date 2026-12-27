package hai704i.hotel.domaine;

/** Une chambre libre pour un séjour, au prix consenti à l'agence qui demande. */
public record Offre(String id, Chambre chambre, Sejour sejour, long prixCentimes) {
}
