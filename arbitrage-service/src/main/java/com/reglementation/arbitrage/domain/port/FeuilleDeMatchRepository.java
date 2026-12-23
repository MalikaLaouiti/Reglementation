package com.reglementation.arbitrage.domain.port;

import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;

public interface FeuilleDeMatchRepository {

    Optional<FeuilleDeMatch> findById(UUID id);

    Optional<FeuilleDeMatch> findByMatchId(UUID matchId);

    boolean existsByMatchId(UUID matchId);

    <S extends FeuilleDeMatch> S save(S feuille);
}
