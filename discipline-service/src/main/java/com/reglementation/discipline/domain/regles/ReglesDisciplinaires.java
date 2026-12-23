package com.reglementation.discipline.domain.regles;

import java.util.Map;

/**
 * What Discipline reads in the rule version of a match. The scale gives, per sanction code, the automatic
 * suspension; the committee may set more in a decision.
 */
public record ReglesDisciplinaires(Map<String, Integer> matchsParSanction, int seuilAvertissements,
                                   int matchsPourCumul, Delais delais) {

    public int matchsPour(String codeSanction) {
        return matchsParSanction.getOrDefault(codeSanction, 0);
    }
}
