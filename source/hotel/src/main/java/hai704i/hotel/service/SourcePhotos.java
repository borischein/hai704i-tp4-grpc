package hai704i.hotel.service;

import hai704i.hotel.domaine.Chambre;
import hai704i.hotel.domaine.Photo;
import java.util.Optional;

/** D'où viennent les photos des chambres (fichiers, ressources...). */
@FunctionalInterface
public interface SourcePhotos {

    /** Vide si la chambre n'a pas de photo. */
    Optional<Photo> photo(Chambre chambre);
}
