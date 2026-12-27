package hai704i.hotel.domaine;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/**
 * Une agence partenaire de l'hôtel, telle que la configuration la décrit.
 *
 * @param tarifPourcent pourcentage du prix de base consenti à cette agence (90 : 90 %)
 * @param peutReserver  faux : l'agence peut chercher et consulter, mais pas réserver
 */
public record AgencePartenaire(String id, String secret, BigDecimal tarifPourcent, boolean peutReserver) {

    /** Comparaison en temps constant : la durée ne dit rien du secret attendu. */
    public boolean secretCorrect(String propose) {
        return propose != null && MessageDigest.isEqual(
                secret.getBytes(StandardCharsets.UTF_8), propose.getBytes(StandardCharsets.UTF_8));
    }

    /** Prix d'un séjour pour CETTE agence, arrondi au centime le plus proche. */
    public long prixSejour(long prixBaseNuitCentimes, int nuits) {
        return BigDecimal.valueOf(prixBaseNuitCentimes)
                .multiply(BigDecimal.valueOf(nuits))
                .multiply(tarifPourcent)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
    }
}
