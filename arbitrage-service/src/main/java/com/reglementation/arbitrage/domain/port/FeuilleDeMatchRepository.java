package com.reglementation.arbitrage.domain.port;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.feuille.StatutFeuille;

public interface FeuilleDeMatchRepository {

    Optional<FeuilleDeMatch> findById(UUID id);

    Optional<FeuilleDeMatch> findByMatchId(UUID matchId);

    boolean existsByMatchId(UUID matchId);

    List<FeuilleDeMatch> findTop50ByStatutOrderByOuverteLeDesc(StatutFeuille statut);

    <S extends FeuilleDeMatch> S save(S feuille);
}
