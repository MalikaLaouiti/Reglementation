package com.reglementation.discipline.infrastructure.persistence;

import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.port.DossierRepository;

interface JpaDossierRepository extends JpaRepository<DossierDeReclamation, UUID>, DossierRepository {
}
