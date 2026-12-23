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
import com.reglementation.discipline.domain.dossier.CibleContestee;
import com.reglementation.discipline.domain.dossier.Deposant;
import com.reglementation.discipline.domain.dossier.DossierDeReclamation;
import com.reglementation.discipline.domain.dossier.EffetDecide;
import com.reglementation.discipline.domain.dossier.RoleDeposant;
import com.reglementation.discipline.domain.dossier.TypeCible;
import com.reglementation.discipline.domain.dossier.TypeDossier;
import com.reglementation.discipline.domain.dossier.TypeEffet;
import com.reglementation.discipline.domain.dossier.Verdict;
import com.reglementation.discipline.domain.event.DomainEvent;
import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.regles.VersionReglementRef;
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
        evenements.addAll(dossiers());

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

    /** One dossier with every optional field empty, one upheld appeal, one suspension. */
    private static ArrayList<DomainEvent> dossiers() {
        UUID club = UUID.randomUUID(), adversaire = UUID.randomUUID();
        var match = new MatchJoue(UUID.randomUUID(), UUID.randomUUID(), club, adversaire,
                new VersionReglementRef(UUID.randomUUID(), 1), T, T);
        var appel = DossierDeReclamation.deposer(new Deposant("u1", RoleDeposant.ENTRAINEUR, club), match,
                TypeDossier.APPEL_SANCTION, new CibleContestee(TypeCible.SANCTION, UUID.randomUUID()), "motif",
                T.plusSeconds(60), T);
        appel.instruire();
        appel.decider(Verdict.FONDEE, new EffetDecide(TypeEffet.ANNULER_SANCTION, null, null, null), "motif", "c1",
                match, T, T);
        var rapport = DossierDeReclamation.ouvrirSurRapport(null, match, "Incident", T);
        rapport.instruire();
        rapport.decider(Verdict.FONDEE, new EffetDecide(TypeEffet.SUSPENDRE, club, UUID.randomUUID(), 2), "motif", "c1",
                match, T, T);
        var evenements = new ArrayList<>(appel.pullEvents());
        evenements.addAll(rapport.pullEvents());
        return evenements;
    }

    private static Suspension suspension() {
        return Suspension.prononcer(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                MotifSuspension.CUMUL_AVERTISSEMENTS, 1, T);
    }
}
