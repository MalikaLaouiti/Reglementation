package com.reglementation.discipline.infrastructure.persistence;

import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.discipline.domain.port.EffectifsEquipes;

@Repository
public class JdbcEffectifsEquipes implements EffectifsEquipes {

    private final JdbcTemplate jdbc;

    JdbcEffectifsEquipes(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean estLicencie(UUID joueurId, UUID equipeId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from licence where joueur_id = ? and equipe_id = ?)",
                Boolean.class, joueurId, equipeId));
    }

    @Override
    public boolean entraine(String entraineurId, UUID equipeId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from encadrement where entraineur_id = ? and equipe_id = ?)",
                Boolean.class, entraineurId, equipeId));
    }

    public void licencier(UUID joueurId, UUID equipeId) {
        jdbc.update("insert into licence (joueur_id, equipe_id) values (?, ?) on conflict do nothing", joueurId, equipeId);
    }

    public void retirerLicence(UUID joueurId, UUID equipeId) {
        jdbc.update("delete from licence where joueur_id = ? and equipe_id = ?", joueurId, equipeId);
    }

    public void affecterEntraineur(String entraineurId, UUID equipeId) {
        jdbc.update("insert into encadrement (entraineur_id, equipe_id) values (?, ?) on conflict do nothing",
                entraineurId, equipeId);
    }
}
