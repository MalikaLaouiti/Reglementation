package com.reglementation.discipline.domain.dossier;

import java.util.UUID;

/** A person acting in their club's name. */
public record Deposant(String utilisateurId, RoleDeposant role, UUID equipeId) {
}
