package hai704i.comparateur.client;

import hai704i.comparateur.modele.Vues.OffreVue;

/**
 * Ce qui reçoit les résultats d'une recherche, au fur et à mesure.
 * La couche client garantit qu'il n'est jamais appelé par deux fils à la fois.
 */
public interface EcouteurRecherche {

    void offre(OffreVue offre);

    /** Un hôtel n'a pas répondu à une agence ; cause : « injoignable », « délai dépassé », « refus »... */
    void echecHotel(String agence, String hotel, String cause, String detail);

    /** Une agence entière a échoué (arrêtée, trop lente...) : ses offres déjà reçues restent valables. */
    void echecAgence(String agence, EchecComparateur echec);

    /** Une agence a terminé normalement (ou a été arrêtée par le comparateur). */
    void finAgence(String agence, boolean annulee);
}
