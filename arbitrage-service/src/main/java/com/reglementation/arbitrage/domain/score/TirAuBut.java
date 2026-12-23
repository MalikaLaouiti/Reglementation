package com.reglementation.arbitrage.domain.score;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A kick from the penalty mark. Never counted in the match score (Law 10). */
@Entity
@Table(name = "tir_au_but")
public class TirAuBut {

    @Id
    private UUID id;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "tireur_id", nullable = false)
    private UUID tireurId;
    @Column(nullable = false)
    private int ordre;
    @Column(nullable = false)
    private boolean reussi;

    protected TirAuBut() {
    }

    TirAuBut(UUID equipeId, UUID tireurId, int ordre, boolean reussi) {
        this.id = UUID.randomUUID();
        this.equipeId = equipeId;
        this.tireurId = tireurId;
        this.ordre = ordre;
        this.reussi = reussi;
    }

    public UUID getEquipeId() { return equipeId; }
    public boolean isReussi() { return reussi; }
}
