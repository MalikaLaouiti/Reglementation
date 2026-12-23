package com.reglementation.arbitrage.infrastructure.persistence;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.arbitrage.domain.port.DesignationsArbitres;

@Repository
class JdbcDesignationsArbitres implements DesignationsArbitres {

    private final JdbcTemplate jdbc;

    JdbcDesignationsArbitres(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public boolean estDesigne(String arbitreId, UUID matchId) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from designation_arbitre where match_id = ? and arbitre_id = ?)",
                Boolean.class, matchId, arbitreId));
    }

    @Override
    public void enregistrer(UUID matchId, String arbitreId, Instant designeLe) {
        // The latest assignment wins, even if events arrive out of order.
        jdbc.update("""
                insert into designation_arbitre (match_id, arbitre_id, designe_le) values (?, ?, ?)
                on conflict (match_id) do update set arbitre_id = excluded.arbitre_id, designe_le = excluded.designe_le
                where designation_arbitre.designe_le < excluded.designe_le""",
                matchId, arbitreId, Timestamp.from(designeLe));
    }
}
