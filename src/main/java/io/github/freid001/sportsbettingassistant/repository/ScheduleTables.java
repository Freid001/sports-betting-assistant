package io.github.freid001.sportsbettingassistant.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.clockworkcastle.quartermaster.repository.Sql;

/**
 * The schedule: saved games coming up (and which teams and competitions play in them), games that have kicked off,
 * and whether results are in. Part of {@link FootballRepository}.
 */
final class ScheduleTables {

    private final JdbcClient db;

    ScheduleTables(JdbcClient db) {
        this.db = db;
    }

    /** Teams with a saved fixture (SCHEDULED or TIMED) kicking off between now and {@code days} from now, soonest first. */
    List<Long> teamsPlayingWithin(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT t FROM (SELECT home_team_id AS t, kickoff_at, status FROM games UNION ALL "
                        + "SELECT away_team_id, kickoff_at, status FROM games) WHERE t IS NOT NULL AND status IN ('SCHEDULED', 'TIMED') "
                        + "AND kickoff_at >= ? AND kickoff_at <= ? GROUP BY t ORDER BY MIN(kickoff_at), t").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString())).query(Sql.map(rs -> rs.getLong(1))).list();
    }

    /** Saved games kicking off in the next {@code days}, soonest first (call-breakdown: extra markets). */
    List<FootballRepository.UpcomingGame> upcomingGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, '') "
                        + "FROM games g LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new FootballRepository.UpcomingGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6)))).list();
    }

    /** Saved games kicking off in the next {@code days} that The Odds API lists, soonest first (Refresh Odds' extra markets). */
    List<FootballRepository.OddsGame> upcomingOddsGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, ''), s.source_id "
                        + "FROM games g JOIN game_sources s ON s.game_id = g.id AND s.source = 'odds' "
                        + "LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new FootballRepository.OddsGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6), rs.getString(7)))).list();
    }

    /**
     * Saved games kicking off in the next {@code days} not matched to The Odds API yet (no event: a match result
     * refresh matches them), soonest first.
     */
    List<FootballRepository.OddsGame> upcomingGamesWithoutOdds(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, '') "
                        + "FROM games g LEFT JOIN game_sources s ON s.game_id = g.id AND s.source = 'odds' "
                        + "LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE s.game_id IS NULL AND g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new FootballRepository.OddsGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6), null))).list();
    }

    /** The teams teamsPlayingWithin lists, in its order, with their names and next kick-off (call-breakdown). */
    List<FootballRepository.TeamNext> nextGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.t, COALESCE(tm.name, ''), MIN(g.kickoff_at) FROM (SELECT home_team_id AS t, kickoff_at, status FROM games UNION ALL "
                        + "SELECT away_team_id, kickoff_at, status FROM games) g LEFT JOIN teams tm ON tm.id = g.t "
                        + "WHERE g.t IS NOT NULL AND g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "GROUP BY g.t ORDER BY MIN(g.kickoff_at), g.t").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new FootballRepository.TeamNext(rs.getLong(1), rs.getString(2), Instant.parse(rs.getString(3))))).list();
    }

    /** Whether GOAL API's game apiId is already saved as finished (its score won't change). */
    boolean savedFinished(long apiId) {
        return Sql.first(db.sql("SELECT 1 FROM game_sources s JOIN games g ON g.id = s.game_id WHERE s.source = 'goal-number' "
                + "AND s.source_id = ? AND g.status = 'FINISHED'").params(Sql.values(String.valueOf(apiId))).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /** How many top scorers (any competition's list) these teams have. */
    int scorersOf(List<Long> teamIds) {
        int n = 0;
        for (long teamId : teamIds) {
            n += Sql.first(db.sql("SELECT COUNT(DISTINCT player_id) FROM scorers WHERE team_id = ?").params(Sql.values(teamId)).query(Sql.map(rs -> rs.getInt(1))).list()).orElse(0);
        }
        return n;
    }

    /** Saved games that kicked off after {@code from} and by {@code to}; only those still without a result if {@code waiting}. */
    List<FootballRepository.KickedOff> kickedOff(Instant from, Instant to, boolean waiting) {
        return db.sql("SELECT competition, id, home_team_id, away_team_id FROM games WHERE kickoff_at > ? AND kickoff_at <= ?"
                        + (waiting ? " AND status IN ('SCHEDULED', 'TIMED', 'IN_PLAY', 'PAUSED', 'LIVE')" : "") + " ORDER BY kickoff_at, id")
                .params(Sql.values(from.toString(), to.toString()))
                .query(Sql.map(rs -> new FootballRepository.KickedOff(rs.getString(1), rs.getLong(2), rs.getObject(3) == null ? null : rs.getLong(3),
                        rs.getObject(4) == null ? null : rs.getLong(4)))).list();
    }

    /** Whether a competition has a saved game kicking off between these times (finished or not). */
    boolean playedBetween(String code, Instant from, Instant to) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at > ? AND kickoff_at <= ? LIMIT 1").params(Sql.values(code, from.toString(), to.toString())).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /**
     * Whether a competition has a game that kicked off between {@code from} and {@code to} and still has no result
     * (not finished, postponed or cancelled): its result is still to come from GOAL API.
     */
    boolean awaitingResult(String code, Instant from, Instant to) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at > ? AND kickoff_at <= ? "
                        + "AND status IN ('SCHEDULED', 'TIMED', 'IN_PLAY', 'PAUSED', 'LIVE') LIMIT 1").params(Sql.values(code, from.toString(), to.toString())).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /** How many finished games are saved for a competition (its results so far this season). */
    int finishedGames(String code) {
        List<Integer> n = db.sql("SELECT COUNT(*) FROM games WHERE competition = ? AND status = 'FINISHED'").params(Sql.values(code)).query(Sql.map(rs -> rs.getInt(1))).list();
        return n.isEmpty() ? 0 : n.get(0);
    }

    /** Competitions with a saved fixture (SCHEDULED or TIMED) kicking off between now and {@code days} from now. */
    List<String> competitionsPlayingWithin(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT DISTINCT competition FROM games WHERE status IN ('SCHEDULED', 'TIMED') "
                        + "AND kickoff_at >= ? AND kickoff_at <= ? ORDER BY competition").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString())).query(Sql.map(rs -> rs.getString(1))).list();
    }
}
