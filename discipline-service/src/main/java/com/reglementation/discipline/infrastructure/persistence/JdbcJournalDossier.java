package com.reglementation.discipline.infrastructure.persistence;

import java.sql.Timestamp;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.discipline.domain.port.JournalDossier;

@Repository
class JdbcJournalDossier implements JournalDossier {

    private final JdbcTemplate jdbc;

    JdbcJournalDossier(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void ajouter(UUID dossierId, Ligne l) {
        jdbc.update("insert into journal_dossier (dossier_id, action, acteur_id, detail, le) values (?, ?, ?, ?, ?)",
                dossierId, l.action(), l.acteurId(), l.detail(), Timestamp.from(l.le()));
    }

    @Override
    public List<Ligne> lire(UUID dossierId) {
        return jdbc.query("select action, acteur_id, detail, le from journal_dossier where dossier_id = ? order by seq",
                (rs, i) -> new Ligne(rs.getString(1), rs.getString(2), rs.getString(3), rs.getTimestamp(4).toInstant()),
                dossierId);
    }
}
