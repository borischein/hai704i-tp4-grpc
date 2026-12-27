package hai704i.hotel.configuration;

import hai704i.hotel.domaine.Adresse;
import hai704i.hotel.domaine.AgencePartenaire;
import hai704i.hotel.domaine.CatalogueHotel;
import hai704i.hotel.domaine.Chambre;
import hai704i.hotel.domaine.InfosHotel;
import hai704i.hotel.domaine.Photo;
import hai704i.hotel.service.ReservationDepot;
import hai704i.hotel.service.ServiceHotel;
import hai704i.hotel.service.SourcePhotos;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.time.Clock;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;

/** Assemble l'hôtel à partir de sa configuration : catalogue, photos, service métier. */
@Configuration
@EnableConfigurationProperties(ProprietesHotel.class)
public class ConfigurationHotel {

    private static final Logger JOURNAL = LoggerFactory.getLogger(ConfigurationHotel.class);

    @Bean
    CatalogueHotel catalogue(ProprietesHotel p) {
        exiger(p.code() != null && p.code().matches("[A-Z]{2,5}"), "hotel.code : 2 à 5 majuscules (préfixe des références)");
        exiger(p.nom() != null && !p.nom().isBlank(), "hotel.nom est obligatoire");
        exiger(p.categorie() >= 1 && p.categorie() <= 5, "hotel.categorie : de 1 à 5 étoiles");
        exiger(p.adresse() != null, "hotel.adresse est obligatoire");
        exiger(!p.chambres().isEmpty(), "au moins une chambre (hotel.chambres[0]...)");
        List<Chambre> chambres = p.chambres().stream().map(c -> {
            exiger(c.numero() != null && c.numero().matches("[A-Za-z0-9]{1,10}"), "numéro de chambre invalide : " + c.numero());
            exiger(c.lits() >= 1, "chambre " + c.numero() + " : au moins un lit");
            exiger(c.prixBaseCentimes() > 0, "chambre " + c.numero() + " : prix de base strictement positif");
            return new Chambre(c.numero(), c.type(), c.lits(), c.prixBaseCentimes(), c.photo(),
                    c.petitDejeunerInclus());
        }).toList();
        Map<String, AgencePartenaire> agences = new LinkedHashMap<>();
        for (ProprietesHotel.Agence a : p.agences()) {
            exiger(a.id() != null && !a.id().isBlank() && a.secret() != null && !a.secret().isBlank(),
                    "agence partenaire sans identifiant ou sans secret");
            exiger(a.tarifPourcent() != null && a.tarifPourcent().signum() > 0, "agence " + a.id() + " : tarif-pourcent > 0");
            agences.put(a.id(), new AgencePartenaire(a.id(), a.secret(), a.tarifPourcent(), a.peutReserver()));
        }
        ProprietesHotel.Adresse ad = p.adresse();
        return new CatalogueHotel(p.code(), new InfosHotel(p.nom(), p.categorie(),
                new Adresse(ad.pays(), ad.ville(), ad.rue(), ad.numero())), chambres, Map.copyOf(agences));
    }

    /** Une photo est une ressource Spring : « classpath:photos/double.jpg » ou « file:./photos/x.png ». */
    @Bean
    SourcePhotos sourcePhotos(ResourceLoader chargeur) {
        return chambre -> {
            if (chambre.photo() == null || chambre.photo().isBlank()) {
                return Optional.empty();
            }
            Resource ressource = chargeur.getResource(chambre.photo());
            if (!ressource.exists()) {
                JOURNAL.warn("photo introuvable pour la chambre {} : {}", chambre.numero(), chambre.photo());
                return Optional.empty();
            }
            try (InputStream in = ressource.getInputStream()) {
                return Optional.of(new Photo(in.readAllBytes(), typeMedia(chambre.photo())));
            } catch (IOException e) {
                throw new UncheckedIOException(e);   // devient INTERNAL : un problème du serveur
            }
        };
    }

    @Bean
    Clock horloge() {
        return Clock.systemDefaultZone();
    }

    @Bean
    ServiceHotel serviceHotel(CatalogueHotel catalogue, ReservationDepot depot, SourcePhotos photos, Clock horloge) {
        return new ServiceHotel(catalogue, depot, photos, horloge);
    }

    /** Une ligne au démarrage : quel hôtel, sur quel port, avec quelles données. */
    @EventListener(ApplicationReadyEvent.class)
    void annoncer(ApplicationReadyEvent e) {
        CatalogueHotel c = e.getApplicationContext().getBean(CatalogueHotel.class);
        ProprietesHotel p = e.getApplicationContext().getBean(ProprietesHotel.class);
        ReservationDepot depot = e.getApplicationContext().getBean(ReservationDepot.class);
        JOURNAL.info("Hôtel « {} » ({}) prêt sur le port {} : {} chambre(s), agences partenaires {}, "
                        + "lenteur simulée {} ms, {} réservation(s) en base ({})",
                c.infos().nom(), c.code(), port, c.chambres().size(), c.agences().keySet(),
                p.lenteur().toMillis(), depot.compter(), url);
    }

    @Value("${spring.grpc.server.port:9090}")
    private int port;

    @Value("${spring.datasource.url:?}")
    private String url;

    private static String typeMedia(String emplacement) {
        String e = emplacement.toLowerCase(Locale.ROOT);
        if (e.endsWith(".png")) {
            return "image/png";
        }
        if (e.endsWith(".webp")) {
            return "image/webp";
        }
        return "image/jpeg";
    }

    private static void exiger(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("configuration de l'hôtel invalide : " + message);
        }
    }
}
