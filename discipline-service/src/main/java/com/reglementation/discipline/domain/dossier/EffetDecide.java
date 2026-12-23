package com.reglementation.discipline.domain.dossier;

import java.util.UUID;

import com.reglementation.discipline.domain.commun.RegleMetierException;

/** The effect of a decision, with the fields that effect needs and no other. */
public record EffetDecide(TypeEffet type, UUID equipeId, UUID personneId, Integer matchsSuspension) {

    public static final EffetDecide AUCUN = new EffetDecide(TypeEffet.AUCUN, null, null, null);

    public EffetDecide {
        boolean equipe = type == TypeEffet.FORFAIT || type == TypeEffet.SUSPENDRE;
        boolean suspension = type == TypeEffet.SUSPENDRE;
        if ((equipeId != null) != equipe) {
            throw new RegleMetierException("equipeId est requis pour FORFAIT et SUSPENDRE seulement");
        }
        if ((personneId != null) != suspension || (matchsSuspension != null) != suspension) {
            throw new RegleMetierException("personneId et matchsSuspension sont requis pour SUSPENDRE seulement");
        }
        if (suspension && matchsSuspension < 1) {
            throw new RegleMetierException("Une suspension porte sur au moins un match");
        }
    }
}
