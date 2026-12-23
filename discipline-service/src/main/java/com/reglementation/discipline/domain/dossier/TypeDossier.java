package com.reglementation.discipline.domain.dossier;

import static com.reglementation.discipline.domain.dossier.TypeEffet.ANNULER_SANCTION;
import static com.reglementation.discipline.domain.dossier.TypeEffet.FORFAIT;
import static com.reglementation.discipline.domain.dossier.TypeEffet.REJOUER_MATCH;
import static com.reglementation.discipline.domain.dossier.TypeEffet.SUSPENDRE;

import java.util.Set;

/** The kind of dossier limits what an upheld claim can lead to. */
public enum TypeDossier {
    RESERVE_QUALIFICATION(Set.of(FORFAIT)),    // an ineligible player loses the match
    RESERVE_TECHNIQUE(Set.of(REJOUER_MATCH)),  // a misapplied law: the match is replayed
    RECLAMATION(Set.of(REJOUER_MATCH, FORFAIT, SUSPENDRE)),
    APPEL_SANCTION(Set.of(ANNULER_SANCTION)),
    RAPPORT_ARBITRE(Set.of(REJOUER_MATCH, FORFAIT, SUSPENDRE));

    private final Set<TypeEffet> effets;

    TypeDossier(Set<TypeEffet> effets) {
        this.effets = effets;
    }

    public Set<TypeEffet> effets() {
        return effets;
    }
}
