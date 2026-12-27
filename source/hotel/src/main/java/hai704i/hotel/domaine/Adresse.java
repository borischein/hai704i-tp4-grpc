package hai704i.hotel.domaine;

/** L'adresse d'un hôtel. Le numéro est du texte : « 12 bis » est un numéro. */
public record Adresse(String pays, String ville, String rue, String numero) {
}
