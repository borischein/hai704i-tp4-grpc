package hai704i.hotel.configuration;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Tout ce qui varie d'un hôtel à l'autre, lu dans la configuration (préfixe « hotel ») :
 * un même JAR, plusieurs hôtels, sans recompiler.
 */
@ConfigurationProperties(prefix = "hotel")
public record ProprietesHotel(
        String code,
        String nom,
        int categorie,
        Adresse adresse,
        @DefaultValue("0ms") Duration lenteur,
        @DefaultValue List<Chambre> chambres,
        @DefaultValue List<Agence> agences) {

    public record Adresse(String pays, String ville, String rue, String numero) {
    }

    public record Chambre(String numero, String type, int lits, long prixBaseCentimes, String photo,
                          @DefaultValue("false") boolean petitDejeunerInclus) {
    }

    public record Agence(String id, String secret, BigDecimal tarifPourcent,
                         @DefaultValue("true") boolean peutReserver) {
    }
}
