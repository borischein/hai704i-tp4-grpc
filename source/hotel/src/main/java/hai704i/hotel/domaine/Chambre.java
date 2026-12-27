package hai704i.hotel.domaine;

/**
 * Une chambre de l'hôtel.
 *
 * @param prixBaseCentimes prix de base d'une nuit : il ne sort jamais de l'hôtel
 * @param photo            emplacement de la photo (« classpath:photos/double.jpg », « file:... »)
 * @param petitDejeunerInclus ajout de l'étape A7
 */
public record Chambre(String numero, String type, int lits, long prixBaseCentimes, String photo,
                      boolean petitDejeunerInclus) {
}
