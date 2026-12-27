package hai704i.hotel.domaine;

/** Les octets d'une image et leur type de média (« image/jpeg »). */
public record Photo(byte[] contenu, String typeMedia) {
}
