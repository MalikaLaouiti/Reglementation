package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/**
 * The sheet is signed and closed: the score on it is the official score. Starts the claim deadlines and counts
 * the matches served by suspended players. Shoot-out goals are apart (2-2, 4-3 on penalties); vainqueurId is
 * null for a draw or an abandoned match. Schema: contracts/arbitrage.evenements.v1/FeuilleDeMatchCloturee.v1.
 */
public record FeuilleDeMatchCloturee(UUID aggregateId, UUID matchId, UUID competitionId, UUID equipeDomicileId,
                                     UUID equipeExterieurId, String motifFin, int scoreDomicile, int scoreExterieur,
                                     Integer tirsAuButDomicile, Integer tirsAuButExterieur, UUID vainqueurId,
                                     Instant occurredAt) implements DomainEvent {
}
