package com.reglementation.arbitrage.infrastructure.persistence;

import java.util.Set;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.arbitrage.domain.port.SuspensionsEnCours;

@Repository
public class JdbcSuspensionsEnCours implements SuspensionsEnCours {

    private final JdbcTemplate jdbc;

    JdbcSuspensionsEnCours(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public Set<UUID> personnesSuspendues(UUID competitionId) {
        return Set.copyOf(jdbc.queryForList(
                "select personne_id from suspension_en_cours where competition_id = ?", UUID.class, competitionId));
    }

    public void ajouter(UUID suspensionId, UUID competitionId, UUID personneId) {
        jdbc.update("""
                insert into suspension_en_cours (suspension_id, competition_id, personne_id) values (?, ?, ?)
                on conflict (suspension_id) do nothing""", suspensionId, competitionId, personneId);
    }

    public void retirer(UUID suspensionId) {
        jdbc.update("delete from suspension_en_cours where suspension_id = ?", suspensionId);
    }
}
