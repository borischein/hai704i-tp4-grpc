package hai704i.hotel.depot.jpa;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.Instant;
import java.time.LocalDate;

/**
 * Une réservation, telle que la base la stocke. Ne sort jamais du paquetage depot.jpa.
 *
 * <p>La clé d'idempotence (agence, id_demande) est une contrainte d'unicité : elle est stockée
 * avec la réservation, donc un rejeu reste reconnu après un redémarrage de l'hôtel.
 */
@Entity
@Table(name = "RESERVATION",
        uniqueConstraints = @UniqueConstraint(name = "UK_RESERVATION_CLE", columnNames = {"agence_id", "id_demande"}),
        indexes = @Index(name = "IX_RESERVATION_CHAMBRE", columnList = "chambre"))
public class ReservationEntite {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long numero;

    @Column(unique = true)
    private String reference;

    @Column(name = "agence_id", nullable = false)
    private String agenceId;

    @Column(name = "id_demande", nullable = false)
    private String idDemande;

    @Column(nullable = false)
    private String chambre;

    @Column(nullable = false)
    private LocalDate arrivee;

    @Column(nullable = false)
    private LocalDate depart;

    @Column(nullable = false)
    private int personnes;

    @Column(nullable = false)
    private long prixCentimes;

    @Column(nullable = false)
    private String nomClient;

    @Column(nullable = false)
    private String prenomClient;

    @Column(nullable = false)
    private Instant creeLe;

    protected ReservationEntite() {
        // exigé par JPA
    }

    ReservationEntite(String agenceId, String idDemande, String chambre, LocalDate arrivee, LocalDate depart,
                      int personnes, long prixCentimes, String nomClient, String prenomClient, Instant creeLe) {
        this.agenceId = agenceId;
        this.idDemande = idDemande;
        this.chambre = chambre;
        this.arrivee = arrivee;
        this.depart = depart;
        this.personnes = personnes;
        this.prixCentimes = prixCentimes;
        this.nomClient = nomClient;
        this.prenomClient = prenomClient;
        this.creeLe = creeLe;
    }

    void attribuerReference(String reference) {
        this.reference = reference;
    }

    Long getNumero() {
        return numero;
    }

    String getReference() {
        return reference;
    }

    String getAgenceId() {
        return agenceId;
    }

    String getIdDemande() {
        return idDemande;
    }

    String getChambre() {
        return chambre;
    }

    LocalDate getArrivee() {
        return arrivee;
    }

    LocalDate getDepart() {
        return depart;
    }

    int getPersonnes() {
        return personnes;
    }

    long getPrixCentimes() {
        return prixCentimes;
    }

    String getNomClient() {
        return nomClient;
    }

    String getPrenomClient() {
        return prenomClient;
    }
}
