package com.reglementation.discipline.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.reglementation.discipline.domain.port.SuspensionRepository;
import com.reglementation.discipline.domain.suspension.Suspension;

interface JpaSuspensionRepository extends JpaRepository<Suspension, UUID>, SuspensionRepository {
}
