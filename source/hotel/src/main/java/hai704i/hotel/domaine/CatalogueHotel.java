package hai704i.hotel.domaine;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Ce qu'un hôtel est : ses informations, ses chambres et ses agences partenaires.
 * Construit au démarrage depuis la configuration : rien de tout cela n'est dans le code.
 *
 * @param code préfixe des références de réservation (« PEY »)
 */
public record CatalogueHotel(String code, InfosHotel infos, List<Chambre> chambres,
                             Map<String, AgencePartenaire> agences) {

    public Optional<Chambre> chambre(String numero) {
        return chambres.stream().filter(c -> c.numero().equals(numero)).findFirst();
    }

    public Optional<AgencePartenaire> agence(String id) {
        return Optional.ofNullable(agences.get(id));
    }
}
