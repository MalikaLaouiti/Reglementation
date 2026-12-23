package com.reglementation.discipline.domain.dossier;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/** The other club's answer to the claim. */
@Embeddable
public record Defense(@Column(name = "equipe_id", nullable = false) UUID equipeId,
                      @Column(name = "auteur_id", nullable = false) String auteurId,
                      @Column(nullable = false) String texte,
                      @Column(name = "deposee_le", nullable = false) Instant deposeeLe) {
}
