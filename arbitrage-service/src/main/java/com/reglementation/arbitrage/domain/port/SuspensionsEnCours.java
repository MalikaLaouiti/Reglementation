package com.reglementation.arbitrage.domain.port;

import java.util.Set;
import java.util.UUID;

/** Local copy of the suspensions decided by discipline-service. */
public interface SuspensionsEnCours {

    /** Everyone who may not take part in the next match of this competition. */
    Set<UUID> personnesSuspendues(UUID competitionId);
}
