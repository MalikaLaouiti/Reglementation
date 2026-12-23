package com.reglementation.discipline.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.reglementation.discipline.domain.event.DomainEvent;
import com.reglementation.discipline.domain.suspension.MotifSuspension;
import com.reglementation.discipline.domain.suspension.Suspension;

/** Every published payload matches its schema in ../contracts, and every schema has its event. */
class EvenementsDisciplineContractTest {

    static final Path CONTRATS = Path.of("../contracts/discipline.evenements.v1");
    static final Instant T = Instant.parse("2026-12-20T15:00:00Z");
    final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    final JsonSchemaFactory schemas = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    @Test
    void chaque_evenement_publie_respecte_son_schema() throws IOException {
        var evenements = new ArrayList<DomainEvent>();
        var purgee = suspension();
        purgee.purgerUnMatch(UUID.randomUUID(), T);
        evenements.addAll(purgee.pullEvents());
        var annulee = suspension();
        annulee.annuler("Appel accepté", T);
        evenements.addAll(annulee.pullEvents());

        var types = new TreeSet<String>();
        for (var e : evenements) {
            types.add(e.type());
            try (var in = Files.newInputStream(CONTRATS.resolve(e.type() + ".v1.schema.json"))) {
                assertThat(schemas.getSchema(in).validate(json.valueToTree(e))).as(e.type()).isEmpty();
            }
        }
        try (var fichiers = Files.list(CONTRATS)) {
            assertThat(types).isEqualTo(fichiers.map(p -> p.getFileName().toString().replace(".v1.schema.json", ""))
                    .collect(Collectors.toCollection(TreeSet::new)));
        }
    }

    private static Suspension suspension() {
        return Suspension.prononcer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                MotifSuspension.CUMUL_AVERTISSEMENTS, 1, T);
    }
}
