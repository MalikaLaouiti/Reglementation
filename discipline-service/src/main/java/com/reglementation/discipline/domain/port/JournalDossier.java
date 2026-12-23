package com.reglementation.discipline.domain.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Audit trail of a dossier: lines are added, never changed. */
public interface JournalDossier {

    record Ligne(String action, String acteurId, String detail, Instant le) {
    }

    void ajouter(UUID dossierId, Ligne ligne);

    List<Ligne> lire(UUID dossierId);
}
