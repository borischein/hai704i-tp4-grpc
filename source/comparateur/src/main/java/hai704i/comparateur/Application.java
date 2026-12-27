package hai704i.comparateur;

import hai704i.comparateur.client.ClientAgences;
import hai704i.comparateur.console.Console;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

/**
 * Le processus comparateur. Argument facultatif : le fichier de configuration
 * (config/comparateur.properties par défaut), qui liste les agences et les délais.
 *
 * <p>UN canal par agence, créé au démarrage et fermé à l'arrêt.
 */
public class Application {

    public static void main(String[] args) throws Exception {
        Path fichier = Path.of(args.length > 0 ? args[0] : "config/comparateur.properties");
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(fichier, StandardCharsets.UTF_8)) {
            p.load(r);
        }
        List<ManagedChannel> canaux = new ArrayList<>();
        List<ClientAgences.Agence> agences = new ArrayList<>();
        for (String cle : Arrays.stream(p.getProperty("agences", "").split(",")).map(String::strip)
                .filter(s -> !s.isEmpty()).toList()) {
            String cible = p.getProperty("agence." + cle + ".cible");
            if (cible == null || cible.contains("://")) {
                throw new IllegalArgumentException("agence." + cle + ".cible : « hôte:port » attendu, pas une URL : " + cible);
            }
            ManagedChannel canal = Grpc.newChannelBuilder(cible, InsecureChannelCredentials.create()).build();
            canaux.add(canal);
            agences.add(new ClientAgences.Agence(cle, p.getProperty("agence." + cle + ".nom", cle), canal));
        }
        long delaiRecherche = Long.parseLong(p.getProperty("delai.recherche.ms", "8000"));
        long delaiAppel = Long.parseLong(p.getProperty("delai.appel.ms", "5000"));
        Path photos = Path.of(p.getProperty("dossier.photos", "photos-recues"));
        try {
            System.out.println("Configuration : " + fichier + " ; deadline recherche " + delaiRecherche
                    + " ms, autres appels " + delaiAppel + " ms (texte clair)");
            new Console(new ClientAgences(agences, delaiRecherche, delaiAppel),
                    new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8)),
                    System.out, System.console() == null, photos).executer();
        } finally {
            for (ManagedChannel canal : canaux) {
                canal.shutdown();
                if (!canal.awaitTermination(5, TimeUnit.SECONDS)) {
                    canal.shutdownNow();
                }
            }
            System.out.println("Canaux fermés. Au revoir.");
        }
    }
}
