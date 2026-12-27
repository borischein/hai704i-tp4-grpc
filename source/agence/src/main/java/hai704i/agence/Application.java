package hai704i.agence;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Le processus d'UNE agence, serveur pour le comparateur et client des hôtels :
 * java -jar agence/target/agence-1.0.0.jar --spring.config.additional-location=file:config/agences/soleil.yaml
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
