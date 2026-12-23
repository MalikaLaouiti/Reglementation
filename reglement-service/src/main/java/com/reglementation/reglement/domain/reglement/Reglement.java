package com.reglementation.reglement.domain.reglement;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import com.reglementation.reglement.domain.commun.AggregateRoot;
import com.reglementation.reglement.domain.commun.EtatInvalideException;
import com.reglementation.reglement.domain.commun.IntrouvableException;
import com.reglementation.reglement.domain.commun.RegleMetierException;
import com.reglementation.reglement.domain.contenu.ContenuReglement;
import com.reglementation.reglement.domain.event.VersionReglementPubliee;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * A competition's regulation and all its versions. Aggregate root: versions change only here.
 * A published version never changes, so any past match can still be judged by the rules it was played under.
 */
@Entity
@Table(name = "reglement")
public class Reglement extends AggregateRoot {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String nom;

    @Column(nullable = false)
    private String sport;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @JoinColumn(name = "reglement_id", nullable = false)
    private List<VersionReglement> versions = new ArrayList<>();

    @Version
    private long version;

    protected Reglement() {
        // JPA
    }

    public static Reglement creer(String nom, String sport) {
        var r = new Reglement();
        r.id = UUID.randomUUID();
        r.nom = Objects.requireNonNull(nom, "nom");
        r.sport = Objects.requireNonNull(sport, "sport");
        return r;
    }

    /** Starts the next draft. One draft at a time, so authors don't overwrite each other's work. */
    public VersionReglement creerBrouillon(LocalDate dateEffet, ContenuReglement contenu) {
        if (versions.stream().anyMatch(v -> v.getStatut() == StatutVersion.BROUILLON)) {
            throw new EtatInvalideException("Un brouillon existe déjà pour ce règlement : publiez-le ou modifiez-le");
        }
        int numero = versions.stream().mapToInt(VersionReglement::getNumero).max().orElse(0) + 1;
        var brouillon = new VersionReglement(numero, Objects.requireNonNull(dateEffet), Objects.requireNonNull(contenu));
        versions.add(brouillon);
        return brouillon;
    }

    public void modifierBrouillon(int numero, LocalDate dateEffet, ContenuReglement contenu) {
        var v = version(numero);
        if (v.getStatut() != StatutVersion.BROUILLON) {
            throw new EtatInvalideException("La version " + numero + " est " + v.getStatut() + " : elle ne peut plus changer");
        }
        v.modifier(Objects.requireNonNull(dateEffet), Objects.requireNonNull(contenu));
    }

    /** Publishes a draft: the previous version in force is archived, and the full content is announced. */
    public void publier(int numero, Instant maintenant) {
        var v = version(numero);
        if (v.getStatut() != StatutVersion.BROUILLON) {
            throw new EtatInvalideException("Seul un brouillon peut être publié ; la version " + numero + " est " + v.getStatut());
        }
        var incoherences = v.getContenu().incoherences();
        if (!incoherences.isEmpty()) {
            throw new RegleMetierException("Version incohérente : " + String.join(" ; ", incoherences));
        }
        versions.stream().filter(x -> x.getStatut() == StatutVersion.PUBLIEE).forEach(VersionReglement::archiver);
        v.publier(maintenant);
        record(new VersionReglementPubliee(id, sport, nom, numero, v.getDateEffet(), v.getContenu(), maintenant));
    }

    public VersionReglement version(int numero) {
        return versions.stream().filter(v -> v.getNumero() == numero).findFirst()
                .orElseThrow(() -> new IntrouvableException("Version " + numero + " inconnue pour le règlement " + id));
    }

    public List<VersionReglement> getVersions() {
        return versions.stream().sorted(Comparator.comparingInt(VersionReglement::getNumero)).toList();
    }

    public UUID getId() {
        return id;
    }

    public String getNom() {
        return nom;
    }

    public String getSport() {
        return sport;
    }
}
