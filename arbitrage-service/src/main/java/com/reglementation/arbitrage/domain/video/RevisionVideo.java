package com.reglementation.arbitrage.domain.video;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A VAR review. The cible is the reviewed fact: a sanction or a goal of this sheet. */
@Entity
@Table(name = "revision_video")
public class RevisionVideo {

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeRevision type;
    @Column(name = "cible_id")
    private UUID cibleId;
    @Column(nullable = false)
    private int minute;
    @Enumerated(EnumType.STRING)
    private DecisionRevision decision;

    protected RevisionVideo() {
    }

    public RevisionVideo(TypeRevision type, UUID cibleId, int minute) {
        this.id = UUID.randomUUID();
        this.type = type;
        this.cibleId = cibleId;
        this.minute = minute;
    }

    public void decider(DecisionRevision decision) {
        this.decision = decision;
    }

    public UUID getId() { return id; }
    public TypeRevision getType() { return type; }
    public UUID getCibleId() { return cibleId; }
    public DecisionRevision getDecision() { return decision; }
}
