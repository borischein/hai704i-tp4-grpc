package hai704i.hotel;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Le processus d'UN hôtel. Ce qui le distingue des autres hôtels vient de la configuration :
 * java -jar hotel/target/hotel-1.0.0.jar --spring.config.additional-location=file:config/hotels/peyrou.yaml
 */
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
