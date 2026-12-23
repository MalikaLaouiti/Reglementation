package com.reglementation.discipline.domain.regles;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

class DelaisTest {

    @Test
    void le_week_end_ne_compte_pas_dans_les_jours_ouvres() {
        var delais = new Delais(2, 2, 7);
        var samedi = Instant.parse("2026-12-19T17:00:00Z");
        assertThat(delais.finReclamation(samedi, ZoneOffset.UTC)).isEqualTo("2026-12-23T00:00:00Z"); // Tuesday included
        assertThat(delais.finAppel(samedi, ZoneOffset.UTC)).isEqualTo("2026-12-27T00:00:00Z");
    }
}
