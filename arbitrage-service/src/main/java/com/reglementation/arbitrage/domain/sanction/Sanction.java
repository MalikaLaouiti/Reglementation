package com.reglementation.arbitrage.domain.sanction;

import java.util.UUID;

import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A disciplinary sanction decided by the referee (caution, sending-off). */
@Entity
@Table(name = "sanction")
public class Sanction {

    @Id
    private UUID id;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "personne_id", nullable = false)
    private UUID personneId;
    @Column(nullable = false)
    private String code;
    @Column(name = "faute_id")
    private UUID fauteId;
    @Column(nullable = false)
    private int minute;
    private String motif;
    @Column(name = "etait_sur_terrain", nullable = false)
    private boolean etaitSurTerrain;
    @Column(nullable = false)
    private boolean annulee;

    protected Sanction() {
    }

    Sanction(UUID equipeId, UUID personneId, String code, UUID fauteId, int minute, String motif,
             boolean etaitSurTerrain) {
        this.id = UUID.randomUUID();
        this.equipeId = equipeId;
        this.personneId = personneId;
        this.code = code;
        this.fauteId = fauteId;
        this.minute = minute;
        this.motif = motif;
        this.etaitSurTerrain = etaitSurTerrain;
    }

    void annuler() {
        annulee = true;
    }

    public boolean isExclusion() { return ReglesDuMatch.EXCLUSION.equals(code); }
    public UUID getId() { return id; }
    public UUID getEquipeId() { return equipeId; }
    public UUID getPersonneId() { return personneId; }
    public String getCode() { return code; }
    public UUID getFauteId() { return fauteId; }
    public int getMinute() { return minute; }
    public String getMotif() { return motif; }
    public boolean isEtaitSurTerrain() { return etaitSurTerrain; }
    public boolean isAnnulee() { return annulee; }
}
