package com.reglementation.discipline.domain.regles;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Embeddable;

/** The rule version pinned for a match: every fact of the match is judged by it. */
@Embeddable
public record VersionReglementRef(UUID reglementId, int numero) {

    public VersionReglementRef {
        Objects.requireNonNull(reglementId, "reglementId");
        if (numero < 1) throw new IllegalArgumentException("numero de version >= 1");
    }
}
