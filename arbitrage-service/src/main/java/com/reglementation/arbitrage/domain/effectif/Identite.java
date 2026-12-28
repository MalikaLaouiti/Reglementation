package com.reglementation.arbitrage.domain.effectif;

import java.util.UUID;

/** How people call a player. Every part may be unknown: the ids stay the reference. */
public record Identite(UUID personneId, UUID equipeId, String nom, Integer numero) {
}
