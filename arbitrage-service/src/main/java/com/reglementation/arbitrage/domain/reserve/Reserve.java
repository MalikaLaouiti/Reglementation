package com.reglementation.arbitrage.domain.reserve;

import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

/** A captain's reserve, written on the sheet by the referee. The club confirms it later, or it lapses. */
@Entity
@Table(name = "reserve")
public class Reserve {

    @Id
    private UUID id;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TypeReserve type;
    @Column(name = "capitaine_id", nullable = false)
    private UUID capitaineId;
    @Column(name = "equipe_id", nullable = false)
    private UUID equipeId;
    @Column(name = "equipe_visee_id", nullable = false)
    private UUID equipeViseeId;
    @Column(nullable = false)
    private String texte;
    private Integer minute;

    protected Reserve() {
    }

    public Reserve(TypeReserve type, UUID capitaineId, UUID equipeId, UUID equipeViseeId, String texte, Integer minute) {
        this.id = UUID.randomUUID();
        this.type = type;
        this.capitaineId = capitaineId;
        this.equipeId = equipeId;
        this.equipeViseeId = equipeViseeId;
        this.texte = texte;
        this.minute = minute;
    }

    public UUID getId() { return id; }
    public TypeReserve getType() { return type; }
    public UUID getCapitaineId() { return capitaineId; }
    public UUID getEquipeId() { return equipeId; }
    public UUID getEquipeViseeId() { return equipeViseeId; }
    public String getTexte() { return texte; }
    public Integer getMinute() { return minute; }
}
