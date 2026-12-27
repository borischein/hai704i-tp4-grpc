package hai704i.hotel.grpc;

import com.google.type.Date;
import hai704i.hotel.contrat.v1.Adresse;
import hai704i.hotel.contrat.v1.InfosHotel;
import hai704i.hotel.contrat.v1.Offre;
import hai704i.hotel.contrat.v1.Personne;
import hai704i.hotel.contrat.v1.Sejour;
import hai704i.hotel.service.RefusHotel;
import java.time.DateTimeException;
import java.time.LocalDate;

/**
 * Le passage entre les messages engendrés (contrat.v1) et le métier (domaine).
 * C'est ici, et seulement ici, que l'on décide comment un prix, une date ou une absence s'écrivent sur le fil.
 */
final class Conversions {

    private Conversions() {
    }

    // ------------------------------------------------------------ message -> métier

    /** Un séjour absent, ou des dates absentes, donnent des valeurs nulles : le service refusera. */
    static hai704i.hotel.domaine.Sejour versMetier(boolean present, Sejour s) {
        if (!present) {
            return null;
        }
        return new hai704i.hotel.domaine.Sejour(
                s.hasArrivee() ? versDate(s.getArrivee()) : null,
                s.hasDepart() ? versDate(s.getDepart()) : null,
                s.getPersonnes());
    }

    static hai704i.hotel.domaine.Personne versMetier(Personne p) {
        return new hai704i.hotel.domaine.Personne(p.getNom().strip(), p.getPrenom().strip());
    }

    /** google.type.Date -> LocalDate ; une date impossible (mois 13) est une demande invalide. */
    static LocalDate versDate(Date d) {
        try {
            return LocalDate.of(d.getYear(), d.getMonth(), d.getDay());
        } catch (DateTimeException e) {
            throw new RefusHotel(RefusHotel.Nature.DEMANDE_INVALIDE, "date invalide : "
                    + d.getYear() + "-" + d.getMonth() + "-" + d.getDay());
        }
    }

    // ------------------------------------------------------------ métier -> message

    static Date versMessage(LocalDate d) {
        return Date.newBuilder().setYear(d.getYear()).setMonth(d.getMonthValue()).setDay(d.getDayOfMonth()).build();
    }

    static Sejour versMessage(hai704i.hotel.domaine.Sejour s) {
        return Sejour.newBuilder()
                .setArrivee(versMessage(s.arrivee()))
                .setDepart(versMessage(s.depart()))
                .setPersonnes(s.personnes())
                .build();
    }

    static InfosHotel versMessage(hai704i.hotel.domaine.InfosHotel h) {
        hai704i.hotel.domaine.Adresse a = h.adresse();
        return InfosHotel.newBuilder()
                .setNom(h.nom())
                .setCategorie(h.categorie())
                .setAdresse(Adresse.newBuilder().setPays(a.pays()).setVille(a.ville())
                        .setRue(a.rue()).setNumero(a.numero()))
                .build();
    }

    /** Le prix de base de la chambre n'est PAS dans le message : seul le prix de l'agence sort de l'hôtel. */
    static Offre versMessage(hai704i.hotel.domaine.Offre o) {
        return Offre.newBuilder()
                .setId(o.id())
                .setTypeChambre(o.chambre().type())
                .setLits(o.chambre().lits())
                .setSejour(versMessage(o.sejour()))
                .setNuits(o.sejour().nuits())
                .setPrixSejourCentimes(o.prixCentimes())
                .setPetitDejeunerInclus(o.chambre().petitDejeunerInclus())   // champ 7, étape A7
                .build();
    }

    static Personne versMessage(hai704i.hotel.domaine.Personne p) {
        return Personne.newBuilder().setNom(p.nom()).setPrenom(p.prenom()).build();
    }
}
