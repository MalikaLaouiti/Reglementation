package com.reglementation.discipline.infrastructure.persistence;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.reglementation.discipline.domain.match.MatchJoue;
import com.reglementation.discipline.domain.match.ReserveDeMatch;
import com.reglementation.discipline.domain.match.SanctionDeMatch;
import com.reglementation.discipline.domain.port.FaitsDeMatch;
import com.reglementation.discipline.domain.regles.VersionReglementRef;

@Repository
class JdbcFaitsDeMatch implements FaitsDeMatch {

    private final JdbcTemplate jdbc;

    JdbcFaitsDeMatch(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void enregistrer(MatchJoue m) {
        jdbc.update("""
                insert into match_joue (match_id, competition_id, equipe_domicile_id, equipe_exterieur_id,
                                        reglement_id, version_reglement, demarre_le)
                values (?, ?, ?, ?, ?, ?, ?) on conflict (match_id) do nothing""",
                m.matchId(), m.competitionId(), m.equipeDomicileId(), m.equipeExterieurId(),
                m.versionReglement().reglementId(), m.versionReglement().numero(), Timestamp.from(m.demarreLe()));
    }

    @Override
    public Optional<MatchJoue> match(UUID matchId) {
        return jdbc.query("select * from match_joue where match_id = ?", (rs, i) -> new MatchJoue(
                uuid(rs, "match_id"), uuid(rs, "competition_id"), uuid(rs, "equipe_domicile_id"),
                uuid(rs, "equipe_exterieur_id"),
                new VersionReglementRef(uuid(rs, "reglement_id"), rs.getInt("version_reglement")),
                rs.getTimestamp("demarre_le").toInstant(),
                rs.getTimestamp("cloturee_le") == null ? null : rs.getTimestamp("cloturee_le").toInstant()),
                matchId).stream().findFirst();
    }

    @Override
    public void cloturer(UUID matchId, Instant le) {
        jdbc.update("update match_joue set cloturee_le = ? where match_id = ?", Timestamp.from(le), matchId);
    }

    @Override
    public void enregistrer(ReserveDeMatch r) {
        jdbc.update("""
                insert into reserve_de_match (reserve_id, match_id, equipe_id, technique) values (?, ?, ?, ?)
                on conflict (reserve_id) do nothing""", r.reserveId(), r.matchId(), r.equipeId(), r.technique());
    }

    @Override
    public Optional<ReserveDeMatch> reserve(UUID reserveId) {
        return jdbc.query("select * from reserve_de_match where reserve_id = ?", (rs, i) -> new ReserveDeMatch(
                uuid(rs, "reserve_id"), uuid(rs, "match_id"), uuid(rs, "equipe_id"), rs.getBoolean("technique")),
                reserveId).stream().findFirst();
    }

    @Override
    public void enregistrer(SanctionDeMatch s) {
        jdbc.update("""
                insert into sanction_de_match (sanction_id, match_id, competition_id, equipe_id, personne_id, code,
                                               minute, motif)
                values (?, ?, ?, ?, ?, ?, ?, ?) on conflict (sanction_id) do nothing""",
                s.sanctionId(), s.matchId(), s.competitionId(), s.equipeId(), s.personneId(), s.code(),
                s.minute(), s.motif());
    }

    @Override
    public void annulerSanction(UUID sanctionId) {
        jdbc.update("update sanction_de_match set annulee = true where sanction_id = ?", sanctionId);
    }

    @Override
    public Optional<SanctionDeMatch> sanctionActive(UUID sanctionId) {
        return jdbc.query("select * from sanction_de_match where sanction_id = ? and not annulee",
                JdbcFaitsDeMatch::sanction, sanctionId).stream().findFirst();
    }

    @Override
    public List<SanctionDeMatch> sanctionsDuMatch(UUID matchId) {
        return jdbc.query("select * from sanction_de_match where match_id = ? and not annulee order by minute",
                JdbcFaitsDeMatch::sanction, matchId);
    }

    @Override
    public List<UUID> personnesAverties(UUID matchId) {
        return jdbc.queryForList("""
                select distinct personne_id from sanction_de_match
                where match_id = ? and code = ? and not annulee""", UUID.class, matchId, SanctionDeMatch.AVERTISSEMENT);
    }

    @Override
    public List<SanctionDeMatch> avertissementsACompter(UUID personneId, UUID competitionId) {
        return jdbc.query("""
                select * from sanction_de_match a
                where a.personne_id = ? and a.competition_id = ? and a.code = ? and not a.annulee
                  and a.suspension_id is null
                  and not exists (select 1 from sanction_de_match e where e.match_id = a.match_id
                                  and e.personne_id = a.personne_id and e.code = ? and not e.annulee)""",
                JdbcFaitsDeMatch::sanction,
                personneId, competitionId, SanctionDeMatch.AVERTISSEMENT, SanctionDeMatch.EXCLUSION);
    }

    @Override
    public void rattacher(Collection<UUID> sanctionIds, UUID suspensionId) {
        sanctionIds.forEach(id -> jdbc.update(
                "update sanction_de_match set suspension_id = ? where sanction_id = ?", suspensionId, id));
    }

    @Override
    public void detacher(UUID suspensionId) {
        jdbc.update("update sanction_de_match set suspension_id = null where suspension_id = ?", suspensionId);
    }

    @Override
    public Optional<UUID> suspensionIssueDe(UUID sanctionId) {
        return jdbc.queryForList("""
                select suspension_id from sanction_de_match where sanction_id = ? and suspension_id is not null""",
                UUID.class, sanctionId).stream().findFirst();
    }

    private static SanctionDeMatch sanction(ResultSet rs, int ligne) throws SQLException {
        return new SanctionDeMatch(uuid(rs, "sanction_id"), uuid(rs, "match_id"), uuid(rs, "competition_id"),
                uuid(rs, "equipe_id"), uuid(rs, "personne_id"), rs.getString("code"),
                rs.getObject("minute", Integer.class), rs.getString("motif"));
    }

    private static UUID uuid(ResultSet rs, String colonne) throws SQLException {
        return rs.getObject(colonne, UUID.class);
    }
}
