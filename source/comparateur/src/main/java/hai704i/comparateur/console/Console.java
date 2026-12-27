package hai704i.comparateur.console;

import hai704i.comparateur.client.ClientAgences;
import hai704i.comparateur.client.DemandeReservation;
import hai704i.comparateur.client.EchecComparateur;
import hai704i.comparateur.client.EcouteurRecherche;
import hai704i.comparateur.modele.Vues.OffreVue;
import hai704i.comparateur.modele.Vues.PhotoVue;
import hai704i.comparateur.modele.Vues.ReservationVue;
import java.awt.Desktop;
import java.awt.GraphicsEnvironment;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.PrintStream;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * La CLI du comparateur : elle lit, affiche, et appelle {@link ClientAgences}.
 * Elle n'importe rien de gRPC : ni message, ni stub, ni statut.
 */
public class Console {

    private final ClientAgences client;
    private final BufferedReader entree;
    private final PrintStream sortie;
    private final boolean reafficherSaisies;
    private final Path dossierPhotos;

    /** Le dernier classement : les commandes voir / photo / reserver désignent une offre par son rang. */
    private List<OffreVue> classement = List.of();
    /** La dernière demande de réservation, gardée pour pouvoir la rejouer à l'identique. */
    private DemandeReservation derniereDemande;

    public Console(ClientAgences client, BufferedReader entree, PrintStream sortie, boolean reafficherSaisies,
                   Path dossierPhotos) {
        this.client = client;
        this.entree = entree;
        this.sortie = sortie;
        this.reafficherSaisies = reafficherSaisies;
        this.dossierPhotos = dossierPhotos;
    }

    public void executer() throws IOException, InterruptedException {
        sortie.println("Comparateur -- agences : " + String.join(", ", client.nomsDesAgences()));
        sortie.println("Tapez « aide » pour la liste des commandes.");
        while (true) {
            sortie.print("> ");
            String ligne = lireLigne();
            if (ligne == null || ligne.strip().equals("quitter")) {
                return;
            }
            String[] mots = ligne.strip().split("\\s+");
            if (mots[0].isEmpty()) {
                continue;
            }
            try {
                executer(mots);
            } catch (EchecComparateur e) {
                sortie.println((e.nature().panne ? "panne : " : "refus : ") + e.nature() + " -- " + e.getMessage());
                if (e.nature() == EchecComparateur.Nature.DELAI_DEPASSE && derniereDemande != null) {
                    sortie.println("(la commande « rejouer » renvoie la même demande, avec la même clé)");
                }
            } catch (NumberFormatException | ArithmeticException e) {
                sortie.println("saisie invalide : un nombre était attendu (au plus deux décimales)");
            } catch (DateTimeParseException e) {
                sortie.println("saisie invalide : date attendue au format AAAA-MM-JJ");
            }
        }
    }

    private void executer(String[] mots) throws IOException, InterruptedException {
        switch (mots[0]) {
            case "aide" -> aide();
            case "chercher" -> chercher();
            case "voir" -> voir(offre(mots));
            case "photo" -> photo(offre(mots), Integer.parseInt(mots[1]));
            case "reserver" -> reserver(offre(mots));
            case "rejouer" -> rejouer();
            default -> sortie.println("commande inconnue : « " + mots[0] + " » (tapez « aide »)");
        }
    }

    private void aide() {
        sortie.println("""
                  chercher      recherche sur toutes les agences ; offres au fil de l'eau, puis classement par prix
                  voir N        détail de l'offre de rang N du dernier classement
                  photo N       photo de la chambre de l'offre N, enregistrée dans un fichier puis ouverte
                  reserver N    réserve l'offre N (prénom, nom) ; propose ensuite de renvoyer la même demande
                  rejouer       renvoie la dernière demande de réservation, à l'identique (même clé)
                  quitter       ferme les canaux et termine""");
    }

    // ------------------------------------------------------------------ chercher

    private void chercher() throws IOException, InterruptedException {
        LocalDate arrivee = LocalDate.parse(lire("arrivée (AAAA-MM-JJ)"));
        LocalDate depart = LocalDate.parse(lire("départ (AAAA-MM-JJ)"));
        int personnes = Integer.parseInt(lire("personnes"));
        String max = lire("prix maximal du séjour en euros (vide : aucun)");
        Long maxCentimes = max.isBlank() ? null : new BigDecimal(max.replace(',', '.')).movePointRight(2).longValueExact();
        String arret = lire("s'arrêter après combien d'offres ? (0 : toutes)");
        int maximum = arret.isBlank() ? 0 : Integer.parseInt(arret);

        List<OffreVue> recues = new ArrayList<>();
        List<String> incidents = new ArrayList<>();
        long debut = System.nanoTime();
        ClientAgences.Recherche[] recherche = new ClientAgences.Recherche[1];
        recherche[0] = client.rechercher(arrivee, depart, personnes, maxCentimes, new EcouteurRecherche() {
            @Override
            public void offre(OffreVue o) {
                recues.add(o);
                sortie.printf("%s  [%s] %s %s, %s %d lit(s), %d nuit(s) : %s%n", temps(debut), o.agence(), o.hotel(),
                        o.etoiles(), o.typeChambre(), o.lits(), o.nuits(), o.prix());
                if (maximum > 0 && recues.size() == maximum) {
                    sortie.println("           " + maximum + " offre(s) reçue(s) : le comparateur annule la recherche");
                    recherche[0].annuler();
                }
            }

            @Override
            public void echecHotel(String agence, String hotel, String cause, String detail) {
                incidents.add(hotel + " (via " + agence + ") : " + cause + " -- " + detail);
                sortie.printf("%s  [%s] %s sans réponse : %s -- %s%n", temps(debut), agence, hotel, cause, detail);
            }

            @Override
            public void echecAgence(String agence, EchecComparateur e) {
                incidents.add("agence " + agence + " : " + e.nature() + " -- " + e.getMessage());
                sortie.printf("%s  [%s] agence en échec : %s -- %s%n", temps(debut), agence, e.nature(), e.getMessage());
            }

            @Override
            public void finAgence(String agence, boolean annulee) {
                sortie.printf("%s  [%s] %s%n", temps(debut), agence, annulee ? "arrêtée à la demande du comparateur" : "terminée");
            }
        });
        recherche[0].attendre(60_000);

        classement = recues.stream().sorted(Comparator.comparingLong(OffreVue::prixCentimes)).toList();
        sortie.println("Classement par prix (" + classement.size() + " offre(s)) :");
        for (int i = 0; i < classement.size(); i++) {
            OffreVue o = classement.get(i);
            sortie.printf("  [%d] %14s  %-20s %-9s %d lit(s)  via %s%n", i + 1, o.prix(), o.hotel(), o.typeChambre(),
                    o.lits(), o.agence());
        }
        if (!incidents.isEmpty()) {
            sortie.println("Sans réponse :");
            incidents.forEach(x -> sortie.println("  - " + x));
        }
    }

    // ------------------------------------------------------------------ voir, photo

    private void voir(OffreVue offre) {
        OffreVue o = client.consulter(offre);
        sortie.println(o.hotel() + " " + o.etoiles() + " -- " + o.adresse());
        sortie.println("  chambre : " + o.typeChambre() + ", " + o.lits() + " lit(s)");
        sortie.println("  séjour  : du " + o.arrivee() + " au " + o.depart() + " (" + o.nuits() + " nuit(s)), "
                + o.personnes() + " personne(s)");
        sortie.println("  prix    : " + o.prix() + " via " + o.agence());
        sortie.println("  offre   : " + o.id());
    }

    private void photo(OffreVue offre, int rang) throws IOException {
        PhotoVue p = client.photo(offre);
        String extension = p.typeMedia().equals("image/png") ? ".png" : ".jpg";
        Files.createDirectories(dossierPhotos);
        Path fichier = dossierPhotos.resolve("offre-" + rang + "-" + offre.cleAgence() + extension);
        Files.write(fichier, p.contenu());
        sortie.println("photo enregistrée : " + fichier.toAbsolutePath() + " (" + p.contenu().length + " octets, "
                + p.typeMedia() + ")");
        if (!GraphicsEnvironment.isHeadless() && Desktop.isDesktopSupported()
                && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            Desktop.getDesktop().open(fichier.toFile());
            sortie.println("photo ouverte dans la visionneuse du système");
        } else {
            sortie.println("(pas d'environnement graphique : ouvrir le fichier avec une visionneuse d'images)");
        }
    }

    // ------------------------------------------------------------------ réserver, rejouer

    private void reserver(OffreVue offre) throws IOException {
        String prenom = lire("prénom");
        String nom = lire("nom");
        derniereDemande = client.demande(offre, prenom, nom);
        sortie.println("demande " + derniereDemande.cle() + " envoyée à " + offre.agence());
        ReservationVue r = client.reserver(derniereDemande);
        afficher("réservée", r);
        if (lire("renvoyer la même demande (rejeu) ? (o/n)").strip().equalsIgnoreCase("o")) {
            ReservationVue rejeu = client.reserver(derniereDemande);
            afficher("renvoyée", rejeu);
            sortie.println(rejeu.reference().equals(r.reference())
                    ? "même référence : la chambre n'a pas été réservée deux fois"
                    : "ATTENTION : référence différente");
        }
    }

    private void rejouer() {
        if (derniereDemande == null) {
            sortie.println("aucune demande à rejouer");
            return;
        }
        sortie.println("demande " + derniereDemande.cle() + " renvoyée à l'identique");
        afficher("réservée", client.reserver(derniereDemande));
    }

    private void afficher(String quoi, ReservationVue r) {
        OffreVue o = r.offre();
        sortie.println(quoi + " : référence " + r.reference() + " -- " + r.prenom() + " " + r.nom() + ", " + o.hotel()
                + ", " + o.typeChambre() + ", du " + o.arrivee() + " au " + o.depart() + ", " + o.prix()
                + " via " + o.agence());
    }

    // ------------------------------------------------------------------ saisie

    private OffreVue offre(String[] mots) {
        if (mots.length < 2) {
            throw new NumberFormatException();
        }
        int rang = Integer.parseInt(mots[1]);
        if (rang < 1 || rang > classement.size()) {
            throw new EchecComparateur(EchecComparateur.Nature.DEMANDE_INVALIDE,
                    "aucune offre de rang " + rang + " (lancer « chercher » d'abord)", null);
        }
        return classement.get(rang - 1);
    }

    private String lire(String invite) throws IOException {
        sortie.print(invite + " : ");
        String ligne = lireLigne();
        return ligne == null ? "" : ligne.strip();
    }

    /** Entrée redirigée (fichier, tube) : la saisie est réaffichée, pour que la session se lise. */
    private String lireLigne() throws IOException {
        String ligne = entree.readLine();
        if (reafficherSaisies && ligne != null) {
            sortie.println(ligne);
        }
        return ligne;
    }

    private static String temps(long debut) {
        return String.format("+%6.3fs", (System.nanoTime() - debut) / 1e9);
    }
}
