package com.reglementation.discipline.application;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.discipline.domain.dossier.EffetDecide;
import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.match.ReserveDeMatch;
import com.reglementation.discipline.domain.match.SanctionDeMatch;
import com.reglementation.discipline.domain.port.EventPublisher;
import com.reglementation.discipline.domain.port.FaitsDeMatch;
import com.reglementation.discipline.domain.port.ReglesLocales;
import com.reglementation.discipline.domain.port.SuspensionRepository;
import com.reglementation.discipline.domain.regles.ReglesDisciplinaires;
import com.reglementation.discipline.domain.suspension.MotifSuspension;
import com.reglementation.discipline.domain.suspension.StatutSuspension;
import com.reglementation.discipline.domain.suspension.Suspension;

/** Suspensions follow the match facts: a sending-off or too many cautions open one, matches played serve it. */
@Service
public class GererSuspensions {

    private final SuspensionRepository suspensions;
    private final FaitsDeMatch faits;
    private final ReglesLocales regles;
    private final EventPublisher events;

    public GererSuspensions(SuspensionRepository suspensions, FaitsDeMatch faits, ReglesLocales regles,
                            EventPublisher events) {
        this.suspensions = suspensions;
        this.faits = faits;
        this.regles = regles;
        this.events = events;
    }

    @Transactional
    public void matchDemarre(MatchJoue match) {
        faits.enregistrer(match);
    }

    @Transactional
    public void reserveFormulee(ReserveDeMatch reserve) {
        faits.enregistrer(reserve);
    }

    /** A sending-off suspends at once. Cautions are counted when the sheet is closed. */
    @Transactional
    public void sanctionAppliquee(SanctionDeMatch sanction, Instant le) {
        faits.enregistrer(sanction);
        if (!SanctionDeMatch.EXCLUSION.equals(sanction.code())) return;
        int matchs = reglesDe(match(sanction.matchId())).matchsPour(sanction.code());
        if (matchs > 0) {
            prononcer(sanction, List.of(sanction), MotifSuspension.EXCLUSION, matchs, le);
        }
    }

    /** The sanction no longer exists: neither does the suspension it led to. */
    @Transactional
    public void sanctionAnnulee(UUID sanctionId, String motif, Instant le) {
        faits.annulerSanction(sanctionId);
        faits.suspensionIssueDe(sanctionId).flatMap(suspensions::findById)
                .filter(s -> s.getStatut() == StatutSuspension.EN_COURS).ifPresent(s -> { // a served one stays served
            s.annuler(motif == null ? "Sanction annulée" : motif, le);
            faits.detacher(s.getId());
            enregistrer(s);
        });
    }

    /**
     * The match counts for suspensions given before its kick-off, then its own cautions are added up.
     * Two suspensions of one person are served one after the other. An abandoned match serves nothing: it may be replayed, and Discipline decides its result.
     * ponytail: matches sit on different partitions, so a late sanction event could miss the next match's closure;
     * recount from match_joue if a real backlog ever lasts longer than the days between two matches.
     */
    @Transactional
    public void feuilleCloturee(UUID matchId, boolean matchAlleASonTerme, Instant le) {
        var match = match(matchId);
        faits.cloturer(matchId, le);
        if (matchAlleASonTerme) {
            var dejaPurge = new HashSet<UUID>();
            suspensions.findByCompetitionIdAndEquipeIdInAndStatutAndPrononceeLeBeforeOrderByPrononceeLe(match.competitionId(),
                    match.equipes(), StatutSuspension.EN_COURS, match.demarreLe()).forEach(s -> {
                        if (!dejaPurge.add(s.getPersonneId())) return;
                        s.purgerUnMatch(matchId, le);
                        enregistrer(s);
                    });
        }
        var bareme = reglesDe(match);
        if (bareme.matchsPourCumul() < 1) return;
        for (var personneId : faits.personnesAverties(matchId)) {
            var avertissements = faits.avertissementsACompter(personneId, match.competitionId());
            if (avertissements.size() >= bareme.seuilAvertissements()) {
                var dernier = avertissements.stream().filter(a -> a.matchId().equals(matchId)).findFirst();
                dernier.ifPresent(d -> prononcer(d, avertissements, MotifSuspension.CUMUL_AVERTISSEMENTS,
                        bareme.matchsPourCumul(), le));
            }
        }
    }

    /** Added by the committee, on top of any automatic suspension. */
    @Transactional
    public void suspendreParDecision(MatchJoue match, EffetDecide effet, Instant le) {
        enregistrer(Suspension.prononcer(effet.personneId(), effet.equipeId(), match.competitionId(), match.matchId(),
                MotifSuspension.DECISION, effet.matchsSuspension(), le));
    }

    @Transactional(readOnly = true)
    public List<Suspension> enCours(UUID personneId) {
        return suspensions.findByPersonneIdAndStatut(personneId, StatutSuspension.EN_COURS);
    }

    private void prononcer(SanctionDeMatch origine, List<SanctionDeMatch> causes,
                           MotifSuspension motif, int matchs, Instant le) {
        var s = Suspension.prononcer(origine.personneId(), origine.equipeId(), origine.competitionId(), origine.matchId(),
                motif, matchs, le);
        faits.rattacher(causes.stream().map(SanctionDeMatch::sanctionId).toList(), s.getId());
        enregistrer(s);
    }

    private void enregistrer(Suspension s) {
        suspensions.save(s);
        events.publish(s.pullEvents());
    }

    /** Missing copies mean an event is still on its way: the failure makes Kafka deliver this one again. */
    private MatchJoue match(UUID matchId) {
        return faits.match(matchId)
                .orElseThrow(() -> new IllegalStateException("Match pas encore reçu : " + matchId));
    }

    private ReglesDisciplinaires reglesDe(MatchJoue match) {
        return regles.pour(match.versionReglement()).orElseThrow(() -> new IllegalStateException(
                "Version de règlement pas encore reçue : " + match.versionReglement()));
    }
}
