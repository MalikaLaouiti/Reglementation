package com.reglementation.arbitrage.application;

import java.time.Clock;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;

/** After the match: signatures and the referee's report. */
@Service
public class CloturerMatch {

    private final ModificationFeuille modification;
    private final Clock clock;

    public CloturerMatch(ModificationFeuille modification, Clock clock) {
        this.modification = modification;
        this.clock = clock;
    }

    @Transactional
    public FeuilleDeMatch cloturer(UUID feuilleId, String arbitre, UUID capitaineDomicileId, UUID capitaineExterieurId) {
        return modification.modifier(feuilleId, (f, r) -> {
            f.cloturer(arbitre, capitaineDomicileId, capitaineExterieurId, clock.instant());
            return f;
        });
    }

    @Transactional
    public void deposerRapport(UUID feuilleId, String arbitre, String texte) {
        modification.modifier(feuilleId, (f, r) -> {
            f.deposerRapport(arbitre, texte, clock.instant());
            return null;
        });
    }

    /** Asked by discipline-service through its event, not by a user. */
    @Transactional
    public void annulerSanctionSurDecision(UUID matchId, UUID sanctionId, String motif) {
        modification.modifierParMatch(matchId, (f, r) -> {
            f.annulerSanctionSurDecision(sanctionId, motif, clock.instant());
            return null;
        });
    }
}
