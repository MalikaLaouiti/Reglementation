package com.reglementation.reglement.domain.contenu;

import java.util.List;

import com.reglementation.reglement.domain.contenu.ContenuReglement.*;

/** A typical football regulation (IFAB Laws, FIFA Disciplinary Code), in league or cup format. */
public final class Football {

    private Football() {
    }

    public static ContenuReglement championnat() {
        return contenu(Format.CHAMPIONNAT, new Departage(MethodeDepartage.AUCUNE, 0, 0));
    }

    public static ContenuReglement coupe() {
        return contenu(Format.COUPE, new Departage(MethodeDepartage.PROLONGATION_PUIS_TIRS_AU_BUT, 2, 15));
    }

    public static ContenuReglement contenu(Format format, Departage departage) {
        return new ContenuReglement(
                new StructureMatch(2, 45, 11, 7, 12, 5, false),
                ModeleScore.BUTS, format, departage,
                List.of(new CodeLibelle("COUP_FRANC_DIRECT", "Coup franc direct"),
                        new CodeLibelle("COUP_FRANC_INDIRECT", "Coup franc indirect"),
                        new CodeLibelle("PENALTY", "Coup de pied de réparation")),
                List.of(new CodeLibelle("AVERTISSEMENT", "Carton jaune"),
                        new CodeLibelle("EXCLUSION", "Carton rouge")),
                2,
                List.of(new LigneBareme("EXCLUSION", "Exclusion directe ou deux avertissements", 1)),
                new CumulAvertissements(3, 1),
                true,
                new ScoreForfait(3, 0),
                new Delais(2, 2, 7),
                List.of(new Regle("LOI-12", "Loi 12", "Fautes et incorrections", Modalite.INTERDICTION)));
    }
}
