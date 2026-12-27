package hai704i.hotel.service;

import hai704i.hotel.domaine.Adresse;
import hai704i.hotel.domaine.AgencePartenaire;
import hai704i.hotel.domaine.CatalogueHotel;
import hai704i.hotel.domaine.Chambre;
import hai704i.hotel.domaine.InfosHotel;
import hai704i.hotel.domaine.Photo;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Le jeu d'essai commun aux tests : un hôtel de deux chambres, deux agences, une date fixe. */
public final class Jeu {

    public static final LocalDate AUJOURDHUI = LocalDate.of(2027, 1, 1);
    public static final AgencePartenaire SOLEIL =
            new AgencePartenaire("soleil", "s-soleil", new BigDecimal("90"), true);
    public static final AgencePartenaire HORIZON =
            new AgencePartenaire("horizon", "s-horizon", new BigDecimal("105"), false);
    public static final byte[] OCTETS_PHOTO = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2, 3};

    private Jeu() {
    }

    public static CatalogueHotel catalogue() {
        return new CatalogueHotel("TST", new InfosHotel("Hôtel d'essai", 3,
                new Adresse("France", "Montpellier", "Rue Foch", "12")),
                List.of(new Chambre("101", "Simple", 1, 7000, "photo-101", false),
                        new Chambre("102", "Double", 2, 11000, null, true)),
                Map.of("soleil", SOLEIL, "horizon", HORIZON));
    }

    public static ServiceHotel service(ReservationDepot depot) {
        SourcePhotos photos = c -> c.photo() == null ? Optional.empty()
                : Optional.of(new Photo(OCTETS_PHOTO, "image/jpeg"));
        return new ServiceHotel(catalogue(), depot, photos,
                Clock.fixed(AUJOURDHUI.atStartOfDay().toInstant(ZoneOffset.UTC), ZoneOffset.UTC));
    }
}
