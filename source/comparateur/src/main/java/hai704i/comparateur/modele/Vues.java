package hai704i.comparateur.modele;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.Locale;

/** Ce que la console affiche : des valeurs simples, sans aucun type gRPC ni Protobuf. */
public final class Vues {

    private Vues() {
    }

    /**
     * Une offre telle que le comparateur la présente.
     *
     * @param agence    nom de l'agence qui la propose
     * @param cleAgence clé de l'agence dans la configuration du comparateur
     * @param id        identifiant donné par l'agence, opaque
     */
    public record OffreVue(String agence, String cleAgence, String id, String hotel, int categorie, String ville,
                           String adresse, String typeChambre, int lits, LocalDate arrivee, LocalDate depart,
                           int personnes, int nuits, long prixCentimes) {

        public String prix() {
            return euros(prixCentimes);
        }

        public String etoiles() {
            return "*".repeat(Math.max(0, categorie));
        }
    }

    public record ReservationVue(String reference, OffreVue offre, String prenom, String nom) {
    }

    public record PhotoVue(byte[] contenu, String typeMedia) {
    }

    /** « 1 234,50 EUR » : espace ordinaire et virgule, quelle que soit la console. */
    public static String euros(long centimes) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator(' ');
        return new DecimalFormat("#,##0.00", s).format(BigDecimal.valueOf(centimes, 2)) + " EUR";
    }
}
