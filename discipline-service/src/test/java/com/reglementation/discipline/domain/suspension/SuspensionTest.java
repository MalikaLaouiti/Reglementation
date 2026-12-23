package com.reglementation.discipline.domain.suspension;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.reglementation.discipline.domain.event.SuspensionAnnulee;
import com.reglementation.discipline.domain.event.SuspensionPrononcee;
import com.reglementation.discipline.domain.event.SuspensionPurgee;

class SuspensionTest {

    static final Instant T = Instant.parse("2026-12-20T15:00:00Z");

    static Suspension suspension(int matchs) {
        return Suspension.prononcer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                MotifSuspension.EXCLUSION, matchs, T);
    }

    @Test
    void deux_matchs_de_suspension_se_purgent_en_deux_matchs() {
        var s = suspension(2);
        s.purgerUnMatch(UUID.randomUUID(), T);
        assertThat(s.matchsRestants()).isEqualTo(1);
        assertThat(s.getStatut()).isEqualTo(StatutSuspension.EN_COURS);

        s.purgerUnMatch(UUID.randomUUID(), T);
        assertThat(s.getStatut()).isEqualTo(StatutSuspension.PURGEE);
        assertThat(s.pullEvents()).hasExactlyElementsOfTypes(SuspensionPrononcee.class, SuspensionPurgee.class);
    }

    @Test
    void carton_rouge_annule_leve_la_suspension() {
        var s = suspension(1);
        s.annuler("Révision vidéo", T);
        s.purgerUnMatch(UUID.randomUUID(), T); // a later match changes nothing
        assertThat(s.getStatut()).isEqualTo(StatutSuspension.ANNULEE);
        assertThat(s.pullEvents()).hasExactlyElementsOfTypes(SuspensionPrononcee.class, SuspensionAnnulee.class);
    }

    @Test
    void suspension_deja_purgee_ne_s_annule_plus() {
        var s = suspension(1);
        s.purgerUnMatch(UUID.randomUUID(), T);
        s.annuler("Appel", T);
        assertThat(s.getStatut()).isEqualTo(StatutSuspension.PURGEE);
    }
}
