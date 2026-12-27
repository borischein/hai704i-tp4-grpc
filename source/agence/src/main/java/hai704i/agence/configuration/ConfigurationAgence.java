package hai704i.agence.configuration;

import hai704i.agence.hotels.AnnuaireHotels;
import hai704i.agence.service.ServiceAgence;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;

/** Assemble l'agence : les canaux vers les hôtels (fermés à l'arrêt), puis le service métier. */
@Configuration
@EnableConfigurationProperties(ProprietesAgence.class)
public class ConfigurationAgence {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ConfigurationAgence.class);

    @Value("${spring.grpc.server.port:9090}")
    private int port;

    /** destroyMethod : Spring appelle close() à l'arrêt, donc chaque canal est fermé. */
    @Bean(destroyMethod = "close")
    AnnuaireHotels annuaireHotels(ProprietesAgence p) {
        if (p.identifiant() == null || p.identifiant().isBlank()) {
            throw new IllegalStateException("configuration de l'agence invalide : agence.identifiant est obligatoire");
        }
        return new AnnuaireHotels(p);
    }

    @Bean
    ServiceAgence serviceAgence(AnnuaireHotels hotels) {
        return new ServiceAgence(hotels.ports(), Clock.systemDefaultZone());
    }

    @EventListener(ApplicationReadyEvent.class)
    void annoncer(ApplicationReadyEvent e) {
        ProprietesAgence p = e.getApplicationContext().getBean(ProprietesAgence.class);
        JOURNAL.info("Agence « {} » (identité {}) prête sur le port {} : {} hôtel(s) {}, deadline par hôtel {} ms",
                p.nom(), p.identifiant(), port, p.hotels().size(),
                p.hotels().stream().map(h -> h.cle() + "=" + h.cible()).toList(), p.delaiHotel().toMillis());
    }
}
