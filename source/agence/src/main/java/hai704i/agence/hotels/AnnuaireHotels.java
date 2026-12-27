package hai704i.agence.hotels;

import hai704i.agence.configuration.ProprietesAgence;
import hai704i.agence.service.PortHotel;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Les hôtels que l'agence interroge, lus dans sa configuration : UN canal par hôtel, créé au
 * démarrage, réutilisé par tous les appels, fermé à l'arrêt. Ajouter un hôtel ne demande aucune
 * recompilation, seulement une entrée de configuration.
 */
public class AnnuaireHotels implements AutoCloseable {

    private static final Logger JOURNAL = LoggerFactory.getLogger(AnnuaireHotels.class);

    private final Map<String, ManagedChannel> canaux = new LinkedHashMap<>();
    private final List<PortHotel> ports = new ArrayList<>();

    public AnnuaireHotels(ProprietesAgence p) {
        for (ProprietesAgence.HotelCible h : p.hotels()) {
            if (h.cible().contains("://")) {
                throw new IllegalStateException("cible de l'hôtel " + h.cle()
                        + " : « hôte:port » attendu, pas une URL (" + h.cible() + ")");
            }
            // texte clair : développement local seulement (TLS : bonus D)
            ManagedChannel canal = Grpc.newChannelBuilder(h.cible(), InsecureChannelCredentials.create()).build();
            canaux.put(h.cle(), canal);
            String nom = h.nom() == null || h.nom().isBlank() ? h.cle() : h.nom();
            ports.add(new ClientHotelGrpc(h.cle(), nom, canal, p.identifiant(), h.secret(), p.delaiHotel()));
        }
    }

    public List<PortHotel> ports() {
        return ports;
    }

    /** Appelé par Spring à l'arrêt : chaque canal libère ses connexions et ses fils. */
    @Override
    public void close() throws InterruptedException {
        for (Map.Entry<String, ManagedChannel> e : canaux.entrySet()) {
            ManagedChannel canal = e.getValue();
            canal.shutdown();
            if (!canal.awaitTermination(5, TimeUnit.SECONDS)) {
                canal.shutdownNow();
            }
            JOURNAL.info("canal vers l'hôtel {} fermé", e.getKey());
        }
    }
}
