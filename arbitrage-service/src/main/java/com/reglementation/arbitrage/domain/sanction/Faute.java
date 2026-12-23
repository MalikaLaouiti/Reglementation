package com.reglementation.arbitrage.domain.sanction;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A foul and the game decision it brings (free kick, penalty kick), even when advantage is played (Law 12). */
@Entity
@Table(name = "faute")
public class Faute {

    @Id
    private UUID id;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "auteur_id", nullable = false)
    private UUID auteurId;
    @Column(nullable = false)
    private int minute;
    @Column(name = "code_decision", nullable = false)
    private String codeDecision;
    @Column(nullable = false)
    private boolean avantage;
    private String description;

    protected Faute() {
    }

    Faute(UUID equipeId, UUID auteurId, int minute, String codeDecision, boolean avantage, String description) {
        this.id = UUID.randomUUID();
        this.equipeId = equipeId;
        this.auteurId = auteurId;
        this.minute = minute;
        this.codeDecision = codeDecision;
        this.avantage = avantage;
        this.description = description;
    }

    public UUID getId() { return id; }
    public UUID getAuteurId() { return auteurId; }
    public String getCodeDecision() { return codeDecision; }
}
