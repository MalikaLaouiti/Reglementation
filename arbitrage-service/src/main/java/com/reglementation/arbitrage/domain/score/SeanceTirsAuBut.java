package com.reglementation.arbitrage.domain.score;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.commun.RegleMetierException;

import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Embeddable;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;

/**
 * Kicks from the penalty mark (Law 10), kept apart from the match score: teams kick in turn. Over 5 kicks each,
 * it stops once one team cannot catch up; then sudden death, pair by pair.
 * Part of the FeuilleDeMatch aggregate: only the root changes it.
 */
@Embeddable
public class SeanceTirsAuBut {

    /** ponytail: 5 kicks per team is fixed by Law 10; move it to ReglesDuMatch if another sport needs shoot-outs. */
    private static final int TIRS_PAR_EQUIPE = 5;

    @OneToMany(cascade = CascadeType.ALL, orphanRemoval = true, fetch = FetchType.EAGER)
    @Fetch(FetchMode.SELECT) // the score is part of every API answer, built after the transaction
    @JoinColumn(name = "feuille_id", nullable = false)
    @OrderBy("ordre") // the first kick tells which team starts each pair
    private List<TirAuBut> tirsAuBut = new ArrayList<>();

    public void tirer(UUID equipeId, UUID adversaireId, UUID tireurId, boolean reussi) {
        long miens = tirs(equipeId), siens = tirs(adversaireId);
        if (miens > siens || (miens == siens && commencee() && !tirsAuBut.get(0).getEquipeId().equals(equipeId))) {
            throw new RegleMetierException("C'est à l'équipe adverse de tirer");
        }
        // ponytail: "every player kicks once before anyone kicks twice" is not checked; add it if a referee asks.
        tirsAuBut.add(new TirAuBut(equipeId, tireurId, tirsAuBut.size() + 1, reussi));
    }

    public boolean commencee() {
        return !tirsAuBut.isEmpty();
    }

    public boolean decidee(UUID equipeA, UUID equipeB) {
        long na = tirs(equipeA), nb = tirs(equipeB);
        int ra = reussisPar(equipeA), rb = reussisPar(equipeB);
        if (na <= TIRS_PAR_EQUIPE && nb <= TIRS_PAR_EQUIPE
                && (ra > rb + TIRS_PAR_EQUIPE - nb || rb > ra + TIRS_PAR_EQUIPE - na)) {
            return true;
        }
        return na == nb && na >= TIRS_PAR_EQUIPE && ra != rb;
    }

    public int reussisPar(UUID equipeId) {
        return (int) tirsAuBut.stream().filter(t -> t.getEquipeId().equals(equipeId) && t.isReussi()).count();
    }

    /** The team with more successful kicks; empty when level or when there was no shoot-out. */
    public Optional<UUID> enTete(UUID equipeA, UUID equipeB) {
        int a = reussisPar(equipeA), b = reussisPar(equipeB);
        return a == b ? Optional.empty() : Optional.of(a > b ? equipeA : equipeB);
    }

    private long tirs(UUID equipeId) {
        return tirsAuBut.stream().filter(t -> t.getEquipeId().equals(equipeId)).count();
    }
}
