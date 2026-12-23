package com.reglementation.discipline.domain.dossier;

import java.util.Set;

/** Who may contest what. The referee does not file: the match report opens the dossier. */
public enum RoleDeposant {
    JOUEUR(Set.of(TypeCible.JOUEUR)),
    CAPITAINE(Set.of(TypeCible.EQUIPE, TypeCible.RESERVE)),
    ENTRAINEUR(Set.of(TypeCible.SANCTION, TypeCible.MATCH, TypeCible.RESERVE)),
    ARBITRE(Set.of());

    private final Set<TypeCible> cibles;

    RoleDeposant(Set<TypeCible> cibles) {
        this.cibles = cibles;
    }

    boolean peutContester(TypeCible cible) {
        return cibles.contains(cible);
    }
}
