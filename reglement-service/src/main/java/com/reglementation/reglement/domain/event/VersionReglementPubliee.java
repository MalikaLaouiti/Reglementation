package com.reglementation.reglement.domain.event;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import com.reglementation.reglement.domain.contenu.ContenuReglement;

/** Full content of a published version: consumers keep their own copy (README G-07, G-20). */
public record VersionReglementPubliee(UUID aggregateId, String sport, String nom, int version, LocalDate dateEffet,
                                      ContenuReglement contenu, Instant occurredAt) implements DomainEvent {

    @Override
    public UUID matchId() {
        return null;
    }

    /** Compacted topic: one record kept per regulation version. */
    @Override
    public String key() {
        return aggregateId + ":" + version;
    }
}
