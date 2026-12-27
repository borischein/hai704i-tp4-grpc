package hai704i.comparateur.client;

import hai704i.agence.contrat.v1.ReserverRequete;
import hai704i.comparateur.modele.Vues.OffreVue;

/**
 * Une demande de réservation, construite UNE fois avec sa clé d'idempotence (id_demande) :
 * la renvoyer telle quelle est sans danger. Opaque pour la console, qui la garde pour rejouer.
 */
public final class DemandeReservation {

    final String cleAgence;
    final ReserverRequete requete;
    private final OffreVue offre;

    DemandeReservation(String cleAgence, ReserverRequete requete, OffreVue offre) {
        this.cleAgence = cleAgence;
        this.requete = requete;
        this.offre = offre;
    }

    public OffreVue offre() {
        return offre;
    }

    /** La clé de rejeu, pour l'afficher. */
    public String cle() {
        return requete.getIdDemande();
    }
}
