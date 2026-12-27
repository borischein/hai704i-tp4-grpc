package hai704i.agence.service;

import hai704i.agence.domaine.Offres.Offre;
import hai704i.agence.domaine.Offres.Personne;
import hai704i.agence.domaine.Offres.Photo;
import hai704i.agence.domaine.Offres.Reservation;
import hai704i.agence.domaine.Offres.Sejour;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/**
 * Ce dont l'agence a besoin d'UN hôtel, dans son propre vocabulaire. Tout échec est une
 * {@link hai704i.agence.domaine.ErreurHotel} : le métier de l'agence ne voit aucun statut gRPC.
 * Réalisation : hai704i.agence.hotels.ClientHotelGrpc.
 */
public interface PortHotel {

    /** La clé de l'hôtel dans la configuration de l'agence (préfixe des identifiants d'offre). */
    String cle();

    /** Le nom à afficher quand l'hôtel échoue. */
    String nom();

    /** Asynchrone : rend la main tout de suite ; échoue avec une ErreurHotel. */
    CompletableFuture<List<Offre>> rechercher(Sejour sejour, Long prixMaxCentimes);

    Offre consulter(String idHotel);

    Photo photo(String idHotel);

    Reservation reserver(String idDemande, String idHotel, Personne client);
}
