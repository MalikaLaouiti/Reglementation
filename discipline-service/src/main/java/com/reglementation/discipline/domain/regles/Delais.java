package com.reglementation.discipline.domain.regles;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.ZoneId;

/** Filing deadlines of a rule version. Each one ends at midnight, after its last day. */
public record Delais(int confirmationReserveJoursOuvres, int reclamationJoursOuvres, int appelJours) {

    public Instant finConfirmationReserve(Instant cloture, ZoneId fuseau) {
        return finJoursOuvres(cloture, confirmationReserveJoursOuvres, fuseau);
    }

    public Instant finReclamation(Instant cloture, ZoneId fuseau) {
        return finJoursOuvres(cloture, reclamationJoursOuvres, fuseau);
    }

    public Instant finAppel(Instant depuis, ZoneId fuseau) {
        return depuis.atZone(fuseau).toLocalDate().plusDays(appelJours + 1L).atStartOfDay(fuseau).toInstant();
    }

    /** ponytail: Monday to Friday, public holidays count as working days; add a calendar if a competition needs it. */
    private static Instant finJoursOuvres(Instant depuis, int jours, ZoneId fuseau) {
        var jour = depuis.atZone(fuseau).toLocalDate();
        for (int restants = jours; restants > 0; ) {
            jour = jour.plusDays(1);
            if (jour.getDayOfWeek() != DayOfWeek.SATURDAY && jour.getDayOfWeek() != DayOfWeek.SUNDAY) restants--;
        }
        return jour.plusDays(1).atStartOfDay(fuseau).toInstant();
    }
}
