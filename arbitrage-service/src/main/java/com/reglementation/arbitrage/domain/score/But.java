package com.reglementation.arbitrage.domain.score;

import java.util.UUID;

import com.reglementation.arbitrage.domain.deroulement.Phase;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

@Entity
@Table(name = "but")
public class But {

    @Id
    private UUID id;
    @Column(name = "equipe_creditee_id", nullable = false)
    private UUID equipeCrediteeId;
    @Column(name = "buteur_id", nullable = false)
    private UUID buteurId;
    @Column(nullable = false)
    private int minute;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeBut type;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Phase phase;
    @Column(nullable = false)
    private boolean annule;

    protected But() {
    }

    But(UUID equipeCrediteeId, UUID buteurId, int minute, TypeBut type, Phase phase) {
        this.id = UUID.randomUUID();
        this.equipeCrediteeId = equipeCrediteeId;
        this.buteurId = buteurId;
        this.minute = minute;
        this.type = type;
        this.phase = phase;
    }

    void annuler() {
        annule = true;
    }

    public UUID getId() { return id; }
    public UUID getEquipeCrediteeId() { return equipeCrediteeId; }
    public UUID getButeurId() { return buteurId; }
    public int getMinute() { return minute; }
    public TypeBut getType() { return type; }
    public Phase getPhase() { return phase; }
    public boolean isAnnule() { return annule; }
}
