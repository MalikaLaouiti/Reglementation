package com.reglementation.reglement.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.reglementation.reglement.domain.contenu.Football;
import com.reglementation.reglement.domain.event.VersionReglementPubliee;

class VersionReglementPublieeContractTest {

    final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

    @Test
    void version_publiee_respecte_son_schema() throws Exception {
        try (InputStream in = Files.newInputStream(
                Path.of("../contracts/reglement.evenements.v1/VersionReglementPubliee.v1.schema.json"))) {
            var schema = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012).getSchema(in);
            var payload = json.valueToTree(new VersionReglementPubliee(UUID.randomUUID(), "FOOTBALL",
                    "Coupe régionale", 1, LocalDate.of(2027, 8, 1), Football.coupe(),
                    Instant.parse("2026-12-20T10:00:00Z")));

            assertThat(schema.validate(payload)).isEmpty();
        }
    }
}
