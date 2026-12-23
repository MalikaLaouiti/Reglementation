package com.reglementation.reglement.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.reglementation.reglement.domain.Reglement;
import com.reglementation.reglement.domain.port.ReglementRepository;

interface JpaReglementRepository extends JpaRepository<Reglement, UUID>, ReglementRepository {
}
