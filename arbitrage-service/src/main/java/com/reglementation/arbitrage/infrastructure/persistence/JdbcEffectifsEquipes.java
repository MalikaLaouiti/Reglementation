package com.reglementation.arbitrage.infrastructure.persistence;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.arbitrage.domain.effectif.Identite;
import com.reglementation.arbitrage.domain.port.EffectifsEquipes;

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

    @Override
    public List<Identite> identites(List<UUID> equipeIds) {
        return equipeIds.stream().flatMap(e -> jdbc.query("select joueur_id, nom, numero from licence where equipe_id = ?",
                (rs, i) -> new Identite(rs.getObject(1, UUID.class), e, rs.getString(2), rs.getObject(3, Integer.class)),
                e).stream()).toList();
    }

    @Override
    public Map<UUID, String> nomsEquipes(List<UUID> equipeIds) {
        var noms = new HashMap<UUID, String>();
        equipeIds.forEach(e -> jdbc.queryForList("select nom from equipe where equipe_id = ?", String.class, e)
                .forEach(nom -> noms.put(e, nom)));
        return noms;
    }

    /** A later event without a name or a number keeps the known ones. */
    public void licencier(UUID joueurId, UUID equipeId, String nom, Integer numero) {
        jdbc.update("""
                insert into licence (joueur_id, equipe_id, nom, numero) values (?, ?, ?, ?)
                on conflict (joueur_id, equipe_id) do update
                set nom = coalesce(excluded.nom, licence.nom), numero = coalesce(excluded.numero, licence.numero)""",
                joueurId, equipeId, nom, numero);
    }

    public void nommerEquipe(UUID equipeId, String nom) {
        jdbc.update("""
                insert into equipe (equipe_id, nom) values (?, ?)
                on conflict (equipe_id) do update set nom = excluded.nom""", equipeId, nom);
    }

    public void retirerLicence(UUID joueurId, UUID equipeId) {
        jdbc.update("delete from licence where joueur_id = ? and equipe_id = ?", joueurId, equipeId);
    }

    public void affecterEntraineur(String entraineurId, UUID equipeId) {
        jdbc.update("insert into encadrement (entraineur_id, equipe_id) values (?, ?) on conflict do nothing",
                entraineurId, equipeId);
    }
}
