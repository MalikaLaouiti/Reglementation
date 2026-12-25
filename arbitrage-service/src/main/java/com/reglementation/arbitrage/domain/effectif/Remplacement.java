package com.reglementation.arbitrage.domain.effectif;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "remplacement")
public class Remplacement {

    @Id
    private UUID id;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "sortant_id", nullable = false)
    private UUID sortantId;
    @Column(name = "entrant_id", nullable = false)
    private UUID entrantId;
    @Column(nullable = false)
    private int minute;

    protected Remplacement() {
    }

    Remplacement(UUID equipeId, UUID sortantId, UUID entrantId, int minute) {
        this.id = UUID.randomUUID();
        this.equipeId = equipeId;
        this.sortantId = sortantId;
        this.entrantId = entrantId;
        this.minute = minute;
    }

    public UUID getId() { return id; }
    public UUID getEquipeId() { return equipeId; }
    public UUID getSortantId() { return sortantId; }
    public UUID getEntrantId() { return entrantId; }
    public int getMinute() { return minute; }
}
