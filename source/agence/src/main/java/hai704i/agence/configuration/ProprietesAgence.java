package hai704i.agence.configuration;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Tout ce qui distingue une agence, lu dans la configuration (préfixe « agence ») :
 * son identité auprès des hôtels, et la liste des hôtels qu'elle interroge.
 *
 * @param identifiant l'identité présentée aux hôtels (métadonnée x-agence-id)
 * @param delaiHotel  la deadline de CHAQUE appel à un hôtel
 */
@ConfigurationProperties(prefix = "agence")
public record ProprietesAgence(
        String identifiant,
        String nom,
        @DefaultValue("2s") Duration delaiHotel,
        @DefaultValue List<HotelCible> hotels) {

    /**
     * @param cle    préfixe des identifiants d'offre de cet hôtel dans l'agence
     * @param cible  « hôte:port », pas une URL
     * @param secret le secret que CET hôtel a attribué à l'agence (métadonnée x-agence-secret)
     */
    public record HotelCible(String cle, String nom, String cible, String secret) {
    }
}
