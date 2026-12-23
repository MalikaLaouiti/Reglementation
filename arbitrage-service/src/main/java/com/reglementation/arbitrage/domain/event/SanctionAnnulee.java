package com.reglementation.arbitrage.domain.event;

import java.time.Instant;
import java.util.UUID;

/** A sanction cancelled (VAR review during the match, or a disciplinary decision). Schema: contracts/arbitrage.evenements.v1/SanctionAnnulee.v1. */
public record SanctionAnnulee(UUID aggregateId, UUID matchId, UUID competitionId, UUID sanctionId, UUID personneId,
                              String codeSanction, String motif, Instant occurredAt) implements DomainEvent {
}
