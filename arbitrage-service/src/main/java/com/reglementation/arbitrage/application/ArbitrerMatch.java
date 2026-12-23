package com.reglementation.arbitrage.application;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.reserve.TypeReserve;
import com.reglementation.arbitrage.domain.score.TypeBut;
import com.reglementation.arbitrage.domain.video.DecisionRevision;
import com.reglementation.arbitrage.domain.video.TypeRevision;

/** During the match: the referee's decisions. Each method is one transaction on one sheet. */
@Service
public class ArbitrerMatch {

    private final ModificationFeuille modification;
    private final Clock clock;

    public ArbitrerMatch(ModificationFeuille modification, Clock clock) {
        this.modification = modification;
        this.clock = clock;
    }

    @Transactional
    public UUID signalerFaute(UUID feuilleId, String arbitre, UUID equipeId, UUID auteurId, int minute,
                              String codeDecision, boolean avantage, String description) {
        return modification.modifier(feuilleId, (f, r) -> f.signalerFaute(arbitre, equipeId, auteurId, minute,
                codeDecision, avantage, description, r, clock.instant()));
    }

    @Transactional
    public UUID appliquerSanction(UUID feuilleId, String arbitre, UUID equipeId, UUID personneId, String code,
                                  UUID fauteId, int minute, String motif) {
        return modification.modifier(feuilleId, (f, r) -> f.appliquerSanction(arbitre, equipeId, personneId, code,
                fauteId, minute, motif, r, clock.instant()));
    }

    @Transactional
    public void remplacer(UUID feuilleId, String arbitre, UUID equipeId, UUID sortantId, UUID entrantId, int minute) {
        modification.modifier(feuilleId, (f, r) -> {
            f.remplacer(arbitre, equipeId, sortantId, entrantId, minute, r, clock.instant());
            return null;
        });
    }

    @Transactional
    public void signalerInterruption(UUID feuilleId, String arbitre, int minute, String motif, int dureeSecondes) {
        modification.modifier(feuilleId, (f, r) -> {
            f.signalerInterruption(arbitre, minute, motif, dureeSecondes);
            return null;
        });
    }

    @Transactional
    public void annoncerTempsAdditionnel(UUID feuilleId, String arbitre, int minutes) {
        modification.modifier(feuilleId, (f, r) -> {
            f.annoncerTempsAdditionnel(arbitre, minutes);
            return null;
        });
    }

    @Transactional
    public FeuilleDeMatch terminerPeriode(UUID feuilleId, String arbitre) {
        return modification.modifier(feuilleId, (f, r) -> {
            f.terminerPeriode(arbitre, r, clock.instant());
            return f;
        });
    }

    @Transactional
    public UUID enregistrerBut(UUID feuilleId, String arbitre, UUID equipeCrediteeId, UUID buteurId, int minute,
                               TypeBut type) {
        return modification.modifier(feuilleId, (f, r) -> f.enregistrerBut(arbitre, equipeCrediteeId, buteurId,
                minute, type, clock.instant()));
    }

    @Transactional
    public void annulerBut(UUID feuilleId, String arbitre, UUID butId, String motif) {
        modification.modifier(feuilleId, (f, r) -> {
            f.annulerBut(arbitre, butId, motif, clock.instant());
            return null;
        });
    }

    @Transactional
    public FeuilleDeMatch tirerAuBut(UUID feuilleId, String arbitre, UUID equipeId, UUID tireurId, boolean reussi) {
        return modification.modifier(feuilleId, (f, r) -> {
            f.tirerAuBut(arbitre, equipeId, tireurId, reussi, clock.instant());
            return f;
        });
    }

    @Transactional
    public FeuilleDeMatch arreter(UUID feuilleId, String arbitre, String motif, UUID equipeEnCauseId) {
        return modification.modifier(feuilleId, (f, r) -> {
            f.arreter(arbitre, motif, equipeEnCauseId, clock.instant());
            return f;
        });
    }

    @Transactional
    public UUID formulerReserve(UUID feuilleId, String arbitre, TypeReserve type, UUID capitaineId, String texte,
                                Integer minute) {
        return modification.modifier(feuilleId, (f, r) -> f.formulerReserve(arbitre, type, capitaineId, texte,
                minute, clock.instant()));
    }

    @Transactional
    public UUID demanderRevisionVideo(UUID feuilleId, String arbitre, TypeRevision type, UUID cibleId, int minute) {
        return modification.modifier(feuilleId, (f, r) -> f.demanderRevisionVideo(arbitre, type, cibleId, minute, r));
    }

    @Transactional
    public void deciderApresRevision(UUID feuilleId, String arbitre, UUID revisionId, DecisionRevision decision) {
        modification.modifier(feuilleId, (f, r) -> {
            f.deciderApresRevision(arbitre, revisionId, decision, clock.instant());
            return null;
        });
    }
}
