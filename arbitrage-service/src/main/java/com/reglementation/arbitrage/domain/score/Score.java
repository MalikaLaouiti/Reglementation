package com.reglementation.arbitrage.domain.score;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.commun.IntrouvableException;
import com.reglementation.arbitrage.domain.deroulement.Phase;

import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;

/** The goals of a match. Part of the FeuilleDeMatch aggregate: only the root changes it. */
@Embeddable
public class Score {

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT) // the score is part of every API answer, built after the transaction
    @JoinColumn(name = "feuille_id", nullable = false)
    private List<But> buts = new ArrayList<>();

    public UUID marquer(UUID equipeCrediteeId, UUID buteurId, int minute, TypeBut type, Phase phase) {
        var but = new But(equipeCrediteeId, buteurId, minute, type, phase);
        buts.add(but);
        return but.getId();
    }

    public void annuler(UUID butId) {
        butActif(butId).orElseThrow(() -> new IntrouvableException("But actif inconnu : " + butId)).annuler();
    }

    public boolean aButActif(UUID butId) {
        return butActif(butId).isPresent();
    }

    public int butsDe(UUID equipeId) {
        return (int) buts.stream().filter(b -> !b.isAnnule() && b.getEquipeCrediteeId().equals(equipeId)).count();
    }

    public List<But> buts() {
        return List.copyOf(buts);
    }

    /** The team in the lead; empty when level. */
    public Optional<UUID> enTete(UUID equipeA, UUID equipeB) {
        int a = butsDe(equipeA), b = butsDe(equipeB);
        return a == b ? Optional.empty() : Optional.of(a > b ? equipeA : equipeB);
    }

    private Optional<But> butActif(UUID butId) {
        return buts.stream().filter(b -> !b.isAnnule() && b.getId().equals(butId)).findFirst();
    }
}
