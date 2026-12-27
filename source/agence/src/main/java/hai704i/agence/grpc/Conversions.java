package hai704i.agence.grpc;

import com.google.type.Date;
import hai704i.agence.contrat.v1.Adresse;
import hai704i.agence.contrat.v1.CauseEchec;
import hai704i.agence.contrat.v1.EchecHotel;
import hai704i.agence.contrat.v1.InfosHotel;
import hai704i.agence.contrat.v1.Offre;
import hai704i.agence.contrat.v1.Personne;
import hai704i.agence.contrat.v1.Sejour;
import hai704i.agence.domaine.ErreurHotel;
import hai704i.agence.domaine.Offres;
import hai704i.agence.domaine.RefusAgence;
import java.time.DateTimeException;
import java.time.LocalDate;

/** Le passage entre les messages du contrat de l'AGENCE et le vocabulaire de l'agence. */
final class Conversions {

    private Conversions() {
    }

    static Offres.Sejour versMetier(boolean present, Sejour s) {
        if (!present) {
            return null;
        }
        return new Offres.Sejour(s.hasArrivee() ? versDate(s.getArrivee()) : null,
                s.hasDepart() ? versDate(s.getDepart()) : null, s.getPersonnes());
    }

    static Offres.Personne versMetier(Personne p) {
        return new Offres.Personne(p.getNom().strip(), p.getPrenom().strip());
    }

    static LocalDate versDate(Date d) {
        try {
            return LocalDate.of(d.getYear(), d.getMonth(), d.getDay());
        } catch (DateTimeException e) {
            throw new RefusAgence(RefusAgence.Nature.DEMANDE_INVALIDE,
                    "date invalide : " + d.getYear() + "-" + d.getMonth() + "-" + d.getDay());
        }
    }

    static Date versMessage(LocalDate d) {
        return Date.newBuilder().setYear(d.getYear()).setMonth(d.getMonthValue()).setDay(d.getDayOfMonth()).build();
    }

    static Offre versMessage(Offres.Offre o) {
        Offres.Adresse a = o.hotel().adresse();
        return Offre.newBuilder()
                .setId(o.id())
                .setHotel(InfosHotel.newBuilder().setNom(o.hotel().nom()).setCategorie(o.hotel().categorie())
                        .setAdresse(Adresse.newBuilder().setPays(a.pays()).setVille(a.ville())
                                .setRue(a.rue()).setNumero(a.numero())))
                .setTypeChambre(o.typeChambre())
                .setLits(o.lits())
                .setSejour(Sejour.newBuilder().setArrivee(versMessage(o.sejour().arrivee()))
                        .setDepart(versMessage(o.sejour().depart())).setPersonnes(o.sejour().personnes()))
                .setNuits(o.nuits())
                .setPrixSejourCentimes(o.prixCentimes())
                .build();
    }

    static Personne versMessage(Offres.Personne p) {
        return Personne.newBuilder().setNom(p.nom()).setPrenom(p.prenom()).build();
    }

    static EchecHotel versMessage(Offres.EchecHotel e) {
        return EchecHotel.newBuilder().setHotel(e.hotel()).setCause(cause(e.nature())).setDetail(e.detail()).build();
    }

    /** Pour le comparateur, la cause suffit : refus, délai, injoignable ou erreur. */
    static CauseEchec cause(ErreurHotel.Nature n) {
        return switch (n) {
            case INJOIGNABLE -> CauseEchec.CAUSE_ECHEC_INJOIGNABLE;
            case DELAI_DEPASSE -> CauseEchec.CAUSE_ECHEC_DELAI_DEPASSE;
            case DEMANDE_INVALIDE, INTROUVABLE, CHAMBRE_PRISE, CLE_DEJA_UTILISEE, AGENCE_REFUSEE,
                 OPERATION_INTERDITE -> CauseEchec.CAUSE_ECHEC_REFUS;
            case ANNULE, ERREUR_HOTEL -> CauseEchec.CAUSE_ECHEC_ERREUR;
        };
    }
}
