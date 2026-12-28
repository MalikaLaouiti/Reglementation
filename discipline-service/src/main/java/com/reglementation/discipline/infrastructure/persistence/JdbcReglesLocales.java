package com.reglementation.discipline.infrastructure.persistence;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.reglementation.discipline.domain.port.ReglesLocales;
import com.reglementation.discipline.domain.regles.Article;
import com.reglementation.discipline.domain.regles.Delais;
import com.reglementation.discipline.domain.regles.ReglesDisciplinaires;
import com.reglementation.discipline.domain.regles.VersionReglementRef;

/** Keeps each published version's full content as received, and reads the values Discipline needs. */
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
    public Optional<ReglesDisciplinaires> pour(VersionReglementRef v) {
        return jdbc.query("select contenu::text from regles_locales where reglement_id = ? and version = ?",
                (rs, i) -> rs.getString(1), v.reglementId(), v.numero()).stream().findFirst().map(this::lire);
    }

    @Override
    public List<Article> articles(VersionReglementRef v) {
        return jdbc.query("""
                select r->>'article', r->>'libelle' from regles_locales,
                       jsonb_array_elements(coalesce(contenu->'regles', '[]'::jsonb)) r
                where reglement_id = ? and version = ?""",
                (rs, i) -> new Article(rs.getString(1), rs.getString(2)), v.reglementId(), v.numero());
    }

    private ReglesDisciplinaires lire(String contenuJson) {
        try {
            JsonNode c = json.readTree(contenuJson);
            var matchs = new HashMap<String, Integer>();
            // Several lines for one code (by reason): the automatic suspension is the lowest, the committee may add.
            c.path("bareme").forEach(l -> matchs.merge(l.path("codeSanction").asText(),
                    l.path("matchsSuspension").asInt(), Math::min));
            var cumul = c.path("cumulAvertissements");
            var delais = c.path("delais");
            return new ReglesDisciplinaires(Map.copyOf(matchs), cumul.path("seuil").asInt(),
                    cumul.path("matchsSuspension").asInt(),
                    new Delais(delais.path("confirmationReserveJoursOuvres").asInt(),
                            delais.path("reclamationJoursOuvres").asInt(), delais.path("appelJours").asInt()));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Copie locale du règlement illisible", e);
        }
    }
}
