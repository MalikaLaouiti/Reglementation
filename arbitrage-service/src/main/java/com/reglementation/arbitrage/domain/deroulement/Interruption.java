package com.reglementation.arbitrage.domain.deroulement;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** Time lost (injury, substitution, VAR...), used by the referee to decide added time (Law 7). */
@Entity
@Table(name = "interruption")
public class Interruption {

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Phase phase;
    @Column(nullable = false)
    private int periode;
    @Column(nullable = false)
    private int minute;
    @Column(nullable = false)
    private String motif;
    @Column(name = "duree_secondes", nullable = false)
    private int dureeSecondes;

    protected Interruption() {
    }

    public Interruption(Phase phase, int periode, int minute, String motif, int dureeSecondes) {
        this.id = UUID.randomUUID();
        this.phase = phase;
        this.periode = periode;
        this.minute = minute;
        this.motif = motif;
        this.dureeSecondes = dureeSecondes;
    }

    public Phase getPhase() { return phase; }
    public int getPeriode() { return periode; }
    public int getDureeSecondes() { return dureeSecondes; }
}
