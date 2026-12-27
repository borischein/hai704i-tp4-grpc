package hai704i.agence.domaine;

import java.time.LocalDate;

/**
 * Le vocabulaire de l'agence, sans gRPC ni Protobuf : ce que l'agence sait d'un hôtel, d'un séjour,
 * d'une offre et d'une réservation. Regroupé ici parce que ce sont de simples valeurs.
 */
public final class Offres {

    private Offres() {
    }

    public record Sejour(LocalDate arrivee, LocalDate depart, int personnes) {
    }

    public record Adresse(String pays, String ville, String rue, String numero) {
    }

    public record InfosHotel(String nom, int categorie, Adresse adresse) {
    }

    /**
     * Une offre de l'agence.
     *
     * @param id identifiant propre à l'agence (« peyrou:O-102-... »), unique même si deux hôtels
     *           emploient les mêmes identifiants
     */
    public record Offre(String id, InfosHotel hotel, String typeChambre, int lits, Sejour sejour, int nuits,
                        long prixCentimes) {
    }

    public record Personne(String nom, String prenom) {
    }

    public record Photo(byte[] contenu, String typeMedia) {
    }

    public record Reservation(String reference, Offre offre, Personne client) {
    }

    /** Un hôtel qui n'a pas donné d'offres, et pourquoi. */
    public record EchecHotel(String hotel, ErreurHotel.Nature nature, String detail) {
    }
}
