package com.reglementation.discipline.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.match.ReserveDeMatch;
import com.reglementation.discipline.domain.match.SanctionDeMatch;

/** Local copy of the match facts Discipline needs (fed by arbitrage-service's events). */
public interface FaitsDeMatch {

    void enregistrer(MatchJoue match);

    Optional<MatchJoue> match(UUID matchId);

    void cloturer(UUID matchId, Instant le);

    void enregistrer(ReserveDeMatch reserve);

    Optional<ReserveDeMatch> reserve(UUID reserveId);

    void enregistrer(SanctionDeMatch sanction);

    void annulerSanction(UUID sanctionId);

    /** Empty when unknown or cancelled. */
    Optional<SanctionDeMatch> sanctionActive(UUID sanctionId);

    /** Cancelled sanctions left out. */
    List<SanctionDeMatch> sanctionsDuMatch(UUID matchId);

    /** People cautioned in this match, cancelled cautions left out. */
    List<UUID> personnesAverties(UUID matchId);

    /**
     * Cautions that still count towards a suspension: not cancelled, not already used, and not from a match where
     * the person was sent off (that match is punished by the sending-off).
     */
    List<SanctionDeMatch> avertissementsACompter(UUID personneId, UUID competitionId);

    void rattacher(Collection<UUID> sanctionIds, UUID suspensionId);

    /** The cautions of a cancelled suspension count again. */
    void detacher(UUID suspensionId);

    Optional<UUID> suspensionIssueDe(UUID sanctionId);
}
