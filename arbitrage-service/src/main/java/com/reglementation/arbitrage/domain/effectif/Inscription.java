package com.reglementation.arbitrage.domain.effectif;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A person on a team sheet, and where they are now (on the pitch, sent off, has played). */
@Entity
@Table(name = "inscription")
public class Inscription {

    @Id
    private UUID id;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "personne_id", nullable = false)
    private UUID personneId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private RoleInscription role;
    @Column(nullable = false)
    private boolean capitaine;
    @Column(name = "sur_terrain", nullable = false)
    private boolean surTerrain;
    @Column(name = "a_joue", nullable = false)
    private boolean aJoue;
    @Column(nullable = false)
    private boolean exclu;

    protected Inscription() {
    }

    Inscription(UUID equipeId, UUID personneId, RoleInscription role, boolean capitaine) {
        this.id = UUID.randomUUID();
        this.equipeId = equipeId;
        this.personneId = personneId;
        this.role = role;
        this.capitaine = capitaine;
        this.surTerrain = role == RoleInscription.TITULAIRE;
        this.aJoue = surTerrain;
    }

    void entrer() {
        surTerrain = true;
        aJoue = true;
    }

    void sortir() {
        surTerrain = false;
    }

    /** Sent off: leaves the pitch for good and cannot be replaced (Law 3). */
    void exclure() {
        exclu = true;
        surTerrain = false;
    }

    /** A sending-off overturned on review before the restart: the player stays in the match. */
    void reintegrer(boolean etaitSurTerrain) {
        exclu = false;
        surTerrain = etaitSurTerrain;
    }

    public UUID getEquipeId() { return equipeId; }
    public UUID getPersonneId() { return personneId; }
    public RoleInscription getRole() { return role; }
    public boolean isCapitaine() { return capitaine; }
    public boolean isSurTerrain() { return surTerrain; }
    public boolean isAJoue() { return aJoue; }
    public boolean isExclu() { return exclu; }
}
