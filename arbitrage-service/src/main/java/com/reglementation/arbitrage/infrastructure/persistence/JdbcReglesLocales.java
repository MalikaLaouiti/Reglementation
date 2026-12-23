package com.reglementation.arbitrage.infrastructure.persistence;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.arbitrage.domain.port.ReglesLocales;
import com.reglementation.arbitrage.domain.regles.ReglesDuMatch;
import com.reglementation.arbitrage.domain.regles.VersionReglementRef;

/** Keeps each published version's full content as received, and reads the values the sheet needs. */
@Repository
public class JdbcReglesLocales implements ReglesLocales {

    private final JdbcTemplate jdbc;
    private final ObjectMapper json;

    JdbcReglesLocales(JdbcTemplate jdbc, ObjectMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    /** A published version never changes: a replayed event leaves the copy as it is. */
    public void enregistrer(UUID reglementId, int version, JsonNode contenu) throws JsonProcessingException {
        jdbc.update("""
                insert into regles_locales (reglement_id, version, contenu) values (?, ?, ?::jsonb)
                on conflict (reglement_id, version) do nothing""",
                reglementId, version, json.writeValueAsString(contenu));
    }

    @Override
    public Optional<ReglesDuMatch> pour(VersionReglementRef v) {
        return jdbc.query("select contenu::text from regles_locales where reglement_id = ? and version = ?",
                (rs, i) -> rs.getString(1), v.reglementId(), v.numero()).stream().findFirst().map(this::lire);
    }

    private ReglesDuMatch lire(String contenuJson) {
        try {
            JsonNode c = json.readTree(contenuJson);
            JsonNode s = c.path("structure");
            JsonNode d = c.path("departage");
            return new ReglesDuMatch(
                    s.path("nombrePeriodes").asInt(),
                    s.path("joueursSurTerrain").asInt(),
                    s.path("joueursMinimum").asInt(),
                    s.path("remplacantsInscritsMax").asInt(),
                    s.path("remplacementsMax").asInt(),
                    s.path("retourRemplacementAutorise").asBoolean(),
                    ReglesDuMatch.Format.valueOf(c.path("format").asText()),
                    ReglesDuMatch.MethodeDepartage.valueOf(d.path("methode").asText()),
                    d.path("nombrePeriodesProlongation").asInt(),
                    codes(c.path("decisionsDeJeu")),
                    codes(c.path("sanctions")),
                    c.path("avertissementsPourExclusion").asInt(),
                    c.path("varUtilisee").asBoolean());
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Copie locale du règlement illisible", e);
        }
    }

    private static Set<String> codes(JsonNode liste) {
        var codes = new HashSet<String>();
        liste.forEach(n -> codes.add(n.path("code").asText()));
        return Set.copyOf(codes);
    }
}
