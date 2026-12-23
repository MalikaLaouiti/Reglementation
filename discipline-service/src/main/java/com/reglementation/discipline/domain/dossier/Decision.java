package com.reglementation.discipline.domain.dossier;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** One committee decision: instance 1, then 2 on appeal. Never changed. */
@Embeddable
public record Decision(@Column(nullable = false) int instance,
                       @Enumerated(EnumType.STRING) @Column(nullable = false) Verdict verdict,
                       @Enumerated(EnumType.STRING) @Column(nullable = false) TypeEffet effet,
                       @Column(name = "equipe_id") UUID equipeId,
                       @Column(name = "personne_id") UUID personneId,
                       @Column(name = "matchs_suspension") Integer matchsSuspension,
                       @Column(nullable = false) String motif,
                       @Column(name = "decideur_id", nullable = false) String decideurId,
                       @Column(name = "rendue_le", nullable = false) Instant rendueLe) {
}
