package com.reglementation.arbitrage.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.reglementation.arbitrage.domain.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.port.FeuilleDeMatchRepository;

interface JpaFeuilleDeMatchRepository extends JpaRepository<FeuilleDeMatch, UUID>, FeuilleDeMatchRepository {
}
