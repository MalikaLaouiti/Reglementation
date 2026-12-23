package com.reglementation.arbitrage.contract;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.networknt.schema.JsonSchemaFactory;
import com.networknt.schema.SpecVersion;
import com.reglementation.arbitrage.domain.event.DomainEvent;
import com.reglementation.arbitrage.domain.feuille.FeuilleDeMatch;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;
import com.reglementation.arbitrage.domain.reserve.TypeReserve;
import com.reglementation.arbitrage.domain.score.TypeBut;
import com.reglementation.arbitrage.domain.video.DecisionRevision;
import com.reglementation.arbitrage.domain.video.TypeRevision;

/**
 * Plays a whole match on the sheet and checks every published payload against its schema in ../contracts.
 * Statistique and the other services read these events: a drift here breaks them silently.
 */
class EvenementsArbitrageContractTest {

    static final Path CONTRATS = Path.of("../contracts/arbitrage.evenements.v1");
    final ObjectMapper json = new ObjectMapper().findAndRegisterModules()
            .disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
    final JsonSchemaFactory schemas = JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012);

    @Test
    void chaque_evenement_publie_respecte_son_schema() throws IOException {
        var evenements = matchComplet();
        var types = new TreeSet<String>();
        for (DomainEvent e : evenements) {
            types.add(e.type());
            try (InputStream in = Files.newInputStream(CONTRATS.resolve(e.type() + ".v1.schema.json"))) {
                assertThat(schemas.getSchema(in).validate(json.valueToTree(e))).as(e.type()).isEmpty();
            }
        }
        try (var fichiers = Files.list(CONTRATS)) {
            var contrats = fichiers.map(p -> p.getFileName().toString().replace(".v1.schema.json", ""))
                    .collect(java.util.stream.Collectors.toCollection(TreeSet::new));
            assertThat(types).as("every schema is exercised, every event has a schema").isEqualTo(contrats);
        }
    }

    private List<DomainEvent> matchComplet() {
        var t = Instant.parse("2026-12-20T15:00:00Z");
        var regles = new ReglesDuMatch(2, 11, 7, 12, 5, false, ReglesDuMatch.Format.CHAMPIONNAT,
                ReglesDuMatch.MethodeDepartage.AUCUNE, 0, Set.of("COUP_FRANC_DIRECT"),
                Set.of("AVERTISSEMENT", "EXCLUSION"), 2, true);
        UUID dom = UUID.randomUUID(), ext = UUID.randomUUID();
        var tDom = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
        var rDom = IntStream.range(0, 5).mapToObj(i -> UUID.randomUUID()).toList();
        var tExt = IntStream.range(0, 11).mapToObj(i -> UUID.randomUUID()).toList();
        var evenements = new ArrayList<DomainEvent>();
        var f = FeuilleDeMatch.ouvrir(UUID.randomUUID(), UUID.randomUUID(), dom, ext,
                new VersionReglementRef(UUID.randomUUID(), 1), "arbitre-1", t);
        f.deposerComposition(dom, tDom, rDom, List.of(UUID.randomUUID()), tDom.get(0), regles, t);
        f.deposerComposition(ext, tExt, List.of(), List.of(), tExt.get(0), regles, t);
        f.formulerReserve("arbitre-1", TypeReserve.QUALIFICATION_PARTICIPATION, tDom.get(0), "Joueur non qualifié", null, t);
        f.donnerCoupEnvoi("arbitre-1", t);
        var faute = f.signalerFaute("arbitre-1", dom, tDom.get(3), 10, "COUP_FRANC_DIRECT", true, "Tacle", regles, t);
        f.appliquerSanction("arbitre-1", dom, tDom.get(3), "AVERTISSEMENT", faute, 10, "Tacle imprudent", regles, t);
        var rouge = f.appliquerSanction("arbitre-1", ext, tExt.get(4), "EXCLUSION", null, 20, null, regles, t);
        var revision = f.demanderRevisionVideo("arbitre-1", TypeRevision.CARTON_ROUGE_DIRECT, rouge, 21, regles);
        f.deciderApresRevision("arbitre-1", revision, DecisionRevision.INFIRMEE, t);
        f.remplacer("arbitre-1", dom, tDom.get(5), rDom.get(0), 60, regles, t);
        f.enregistrerBut("arbitre-1", dom, tDom.get(9), 62, TypeBut.NORMAL, t);
        var but = f.enregistrerBut("arbitre-1", ext, tDom.get(2), 65, TypeBut.CONTRE_SON_CAMP, t);
        var revisionBut = f.demanderRevisionVideo("arbitre-1", TypeRevision.BUT, but, 66, regles);
        f.deciderApresRevision("arbitre-1", revisionBut, DecisionRevision.INFIRMEE, t);
        f.terminerPeriode("arbitre-1", regles, t);
        evenements.addAll(f.pullEvents());
        f.arreter("arbitre-1", "Orage", null, t);
        f.cloturer("arbitre-1", tDom.get(0), tExt.get(0), t);
        f.deposerRapport("arbitre-1", "Match arrêté pour orage à la 70e", t);
        evenements.addAll(f.pullEvents());
        return evenements;
    }
}
