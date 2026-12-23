package com.reglementation.reglement.domain.reglement;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.reglementation.reglement.domain.contenu.ContenuReglement;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** One version of a regulation. Changed only through Reglement; frozen once published (README G-01). */
@Entity
@Table(name = "version_reglement")
public class VersionReglement {

    @Id
    private UUID id;

    @Column(nullable = false)
    private int numero;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutVersion statut;

    @Column(name = "date_effet", nullable = false)
    private LocalDate dateEffet;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false)
    private ContenuReglement contenu;

    @Column(name = "publiee_le")
    private Instant publieeLe;

    protected VersionReglement() {
        // JPA
    }

    VersionReglement(int numero, LocalDate dateEffet, ContenuReglement contenu) {
        this.id = UUID.randomUUID();
        this.numero = numero;
        this.statut = StatutVersion.BROUILLON;
        this.dateEffet = dateEffet;
        this.contenu = contenu;
    }

    void modifier(LocalDate dateEffet, ContenuReglement contenu) {
        this.dateEffet = dateEffet;
        this.contenu = contenu;
    }

    void publier(Instant maintenant) {
        statut = StatutVersion.PUBLIEE;
        publieeLe = maintenant;
    }

    void archiver() {
        statut = StatutVersion.ARCHIVEE;
    }

    public int getNumero() {
        return numero;
    }

    public StatutVersion getStatut() {
        return statut;
    }

    public LocalDate getDateEffet() {
        return dateEffet;
    }

    public ContenuReglement getContenu() {
        return contenu;
    }

    public Instant getPublieeLe() {
        return publieeLe;
    }
}
