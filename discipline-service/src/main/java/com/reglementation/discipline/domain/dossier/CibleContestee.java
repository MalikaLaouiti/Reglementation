package com.reglementation.discipline.domain.dossier;

import java.util.Objects;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

@Embeddable
public record CibleContestee(@Enumerated(EnumType.STRING) @Column(name = "cible_type", nullable = false) TypeCible type,
                             @Column(name = "cible_id", nullable = false) UUID id) {

    public CibleContestee {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(id, "id");
    }
}
