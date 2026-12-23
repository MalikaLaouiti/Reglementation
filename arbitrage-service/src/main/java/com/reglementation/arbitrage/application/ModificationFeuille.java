package com.reglementation.arbitrage.application;

import java.util.UUID;
import java.util.function.BiFunction;

import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.reglementation.arbitrage.domain.commun.IntrouvableException;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.port.EventPublisher;
import com.reglementation.arbitrage.domain.port.FeuilleDeMatchRepository;
import com.reglementation.arbitrage.domain.port.ReglesLocales;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;

/**
 * The shape of every command on a sheet: load it with its pinned rules, call one root method,
 * save (optimistic lock), and write the recorded events to the outbox, all in the caller's transaction.
 */
@Component
public class ModificationFeuille {

    private final FeuilleDeMatchRepository feuilles;
    private final ReglesLocales regles;
    private final EventPublisher events;

    public ModificationFeuille(FeuilleDeMatchRepository feuilles, ReglesLocales regles, EventPublisher events) {
        this.feuilles = feuilles;
        this.regles = regles;
        this.events = events;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T modifier(UUID feuilleId, BiFunction<FeuilleDeMatch, ReglesDuMatch, T> action) {
        return appliquer(charger(feuilleId), action);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T modifierParMatch(UUID matchId, BiFunction<FeuilleDeMatch, ReglesDuMatch, T> action) {
        return appliquer(feuilles.findByMatchId(matchId)
                .orElseThrow(() -> new IntrouvableException("Aucune feuille pour le match " + matchId)), action);
    }

    public FeuilleDeMatch charger(UUID feuilleId) {
        return feuilles.findById(feuilleId)
                .orElseThrow(() -> new IntrouvableException("Feuille de match inconnue : " + feuilleId));
    }

    private <T> T appliquer(FeuilleDeMatch feuille, BiFunction<FeuilleDeMatch, ReglesDuMatch, T> action) {
        var reglesDuMatch = regles.pour(feuille.getVersionReglement()).orElseThrow(() -> new IllegalStateException(
                "Version de règlement épinglée absente de la copie locale : " + feuille.getVersionReglement()));
        T resultat = action.apply(feuille, reglesDuMatch);
        feuilles.save(feuille);
        events.publish(feuille.pullEvents());
        return resultat;
    }
}
