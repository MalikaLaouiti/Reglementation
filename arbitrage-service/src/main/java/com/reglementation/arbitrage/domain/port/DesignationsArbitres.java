package com.reglementation.arbitrage.domain.port;

import java.time.Instant;
import java.util.UUID;

/** Local projection of the platform Arbitre service's assignments. */
public interface DesignationsArbitres {

    boolean estDesigne(String arbitreId, UUID matchId);

    void enregistrer(UUID matchId, String arbitreId, Instant designeLe);
}
