package com.reglementation.discipline.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.StatutDossier;
import com.reglementation.discipline.domain.dossier.TypeCible;

public interface DossierRepository {

    Optional<DossierDeReclamation> findById(UUID id);

    boolean existsByMatchIdAndEquipeDeposanteIdAndCibleTypeAndCibleId(UUID matchId, UUID equipeId, TypeCible type,
                                                                      UUID cibleId);

    List<DossierDeReclamation> findByStatutOrderByDeposeLe(StatutDossier statut);

    List<DossierDeReclamation> findByStatutAndAppelLimiteLessThanEqual(StatutDossier statut, Instant maintenant);

    <S extends DossierDeReclamation> S save(S dossier);
}
