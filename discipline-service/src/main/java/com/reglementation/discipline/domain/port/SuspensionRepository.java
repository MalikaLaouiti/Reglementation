package com.reglementation.discipline.domain.port;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.discipline.domain.suspension.StatutSuspension;
import com.reglementation.discipline.domain.suspension.Suspension;

public interface SuspensionRepository {

    Optional<Suspension> findById(UUID id);

    List<Suspension> findByPersonneIdAndStatut(UUID personneId, StatutSuspension statut);

    List<Suspension> findByCompetitionIdAndEquipeIdInAndStatutAndPrononceeLeBeforeOrderByPrononceeLe(
            UUID competitionId, Collection<UUID> equipeIds, StatutSuspension statut, Instant avant);

    <S extends Suspension> S save(S suspension);
}
