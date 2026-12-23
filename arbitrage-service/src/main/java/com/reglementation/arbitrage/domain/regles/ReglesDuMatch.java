package com.reglementation.arbitrage.domain.regles;

import java.util.Set;

/**
 * The values of the pinned rule version that the match sheet needs (copy of reglement-service's
 * VersionReglementPubliee). Nothing here is hard-coded: every competition sets its own values.
 */
public record ReglesDuMatch(
        int nombrePeriodes,
        int joueursSurTerrain,
        int joueursMinimum,
        int remplacantsInscritsMax,
        int remplacementsMax,
        boolean retourRemplacementAutorise,
        Format format,
        MethodeDepartage methodeDepartage,
        int nombrePeriodesProlongation,
        Set<String> decisionsDeJeu,
        Set<String> sanctions,
        int avertissementsPourExclusion,
        boolean varUtilisee) {

    public enum Format { CHAMPIONNAT, COUPE }

    public enum MethodeDepartage { AUCUNE, PROLONGATION_PUIS_TIRS_AU_BUT, TIRS_AU_BUT }

    /** ponytail: sanction meaning carried by these catalogue codes; add a nature per code if a sport needs others. */
    public static final String AVERTISSEMENT = "AVERTISSEMENT";
    public static final String EXCLUSION = "EXCLUSION";
}
