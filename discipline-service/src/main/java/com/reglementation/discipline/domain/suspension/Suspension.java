package com.reglementation.discipline.domain.suspension;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import com.reglementation.discipline.domain.commun.AggregateRoot;
import com.reglementation.discipline.domain.event.SuspensionAnnulee;
import com.reglementation.discipline.domain.event.SuspensionPrononcee;
import com.reglementation.discipline.domain.event.SuspensionPurgee;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

/**
 * Matches a person must miss, served in the next official matches of their team in the same competition.
 * Aggregate root. States: EN_COURS -> PURGEE or ANNULEE.
 */
@Entity
@Table(name = "suspension")
public class Suspension extends AggregateRoot {

    @Id
    private UUID id;
    @Column(name = "personne_id", nullable = false)
    private UUID personneId;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "competition_id", nullable = false)
    private UUID competitionId;
    @Column(name = "match_origine_id", nullable = false)
    private UUID matchOrigineId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private MotifSuspension motif;
    @Column(name = "matchs_prononces", nullable = false)
    private int matchsPrononces;
    @Column(name = "matchs_purges", nullable = false)
    private int matchsPurges;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private StatutSuspension statut;
    @Column(name = "prononcee_le", nullable = false)
    private Instant prononceeLe;

    @Version
    private long version;

    protected Suspension() {
        // JPA
    }

    public static Suspension prononcer(UUID personneId, UUID equipeId, UUID competitionId, UUID matchOrigineId,
                                       MotifSuspension motif, int matchs, Instant maintenant) {
        if (matchs < 1) throw new IllegalArgumentException("Une suspension porte sur au moins un match");
        var s = new Suspension();
        s.id = UUID.randomUUID();
        s.personneId = Objects.requireNonNull(personneId, "personneId");
        s.equipeId = Objects.requireNonNull(equipeId, "equipeId");
        s.competitionId = Objects.requireNonNull(competitionId, "competitionId");
        s.matchOrigineId = Objects.requireNonNull(matchOrigineId, "matchOrigineId");
        s.motif = Objects.requireNonNull(motif, "motif");
        s.matchsPrononces = matchs;
        s.statut = StatutSuspension.EN_COURS;
        s.prononceeLe = Objects.requireNonNull(maintenant, "maintenant");
        s.record(new SuspensionPrononcee(s.id, matchOrigineId, competitionId, equipeId, personneId, motif.name(),
                matchs, maintenant));
        return s;
    }

    /** The team played a match without this person. */
    public void purgerUnMatch(UUID matchPurgeId, Instant maintenant) {
        if (statut != StatutSuspension.EN_COURS) return;
        matchsPurges++;
        if (matchsRestants() == 0) {
            statut = StatutSuspension.PURGEE;
            record(new SuspensionPurgee(id, matchOrigineId, competitionId, equipeId, personneId, matchPurgeId, maintenant));
        }
    }

    /** Its sanction was cancelled (VAR or appeal). A suspension already served stays as it is. */
    public void annuler(String motifAnnulation, Instant maintenant) {
        if (statut != StatutSuspension.EN_COURS) return;
        statut = StatutSuspension.ANNULEE;
        record(new SuspensionAnnulee(id, matchOrigineId, competitionId, equipeId, personneId, motifAnnulation, maintenant));
    }

    public int matchsRestants() {
        return matchsPrononces - matchsPurges;
    }

    public UUID getId() { return id; }
    public UUID getPersonneId() { return personneId; }
    public UUID getEquipeId() { return equipeId; }
    public UUID getCompetitionId() { return competitionId; }
    public UUID getMatchOrigineId() { return matchOrigineId; }
    public MotifSuspension getMotif() { return motif; }
    public int getMatchsPrononces() { return matchsPrononces; }
    public StatutSuspension getStatut() { return statut; }
    public Instant getPrononceeLe() { return prononceeLe; }
}
