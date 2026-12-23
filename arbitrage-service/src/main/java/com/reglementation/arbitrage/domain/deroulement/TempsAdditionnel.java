package com.reglementation.arbitrage.domain.deroulement;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Minimum added time the referee announces at the end of a period. */
@Entity
@Table(name = "temps_additionnel")
public class TempsAdditionnel {

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Phase phase;
    @Column(nullable = false)
    private int periode;
    @Column(nullable = false)
    private int minutes;

    protected TempsAdditionnel() {
    }

    public TempsAdditionnel(Phase phase, int periode, int minutes) {
        this.id = UUID.randomUUID();
        this.phase = phase;
        this.periode = periode;
        this.minutes = minutes;
    }

    public Phase getPhase() { return phase; }
    public int getPeriode() { return periode; }
}
