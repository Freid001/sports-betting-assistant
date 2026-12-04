package io.github.freid001.sportsbettingassistant.repository;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;

/** League tables: GOAL API's own (standings), or one worked out from the saved results. Part of {@link FootballRepository}. */
final class StandingsTables {

    private final Store store;
    private final JdbcClient db;
    private final FootballRepository tables;   // competition names, the season's start

    StandingsTables(Store store, JdbcClient db, FootballRepository tables) {
        this.store = store;
        this.db = db;
        this.tables = tables;
    }

    /**
     * Saves a league table (replaces that competition's). Rows: teamId, teamName, position, played, won, draw,
     * lost, goalsFor, goalsAgainst, points, group.
     */
    void save(String code, List<Map<String, Object>> rows) {
        store.transaction(() -> {
            db.sql("DELETE FROM standings WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> r : rows) {
                // the team is in teams (its name there, not copied here)
                db.sql("INSERT OR IGNORE INTO teams (id, name) VALUES (?, ?)").params(Sql.values(r.get("teamId"),
                        r.get("teamName") == null ? String.valueOf(r.get("teamId")) : r.get("teamName"))).update();
                db.sql("INSERT OR REPLACE INTO standings (competition, team_id, position, played, won, draw, "
                        + "lost, goals_for, goals_against, points, grp) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(code, r.get("teamId"), r.get("position"), r.get("played"), r.get("won"),
                        r.get("draw"), r.get("lost"), r.get("goalsFor"), r.get("goalsAgainst"), r.get("points"), r.get("group"))).update();
            }
            store.markRefreshed("standings/" + code, Instant.now());
        });
    }

    /**
     * A league table: GOAL API's own if saved, else worked out from saved results (league / group games only,
     * not knockouts), in football-data.org's standings format: points, then goal difference, then goals scored.
     */
    Optional<StatsAnswers.Standings> table(String code) {
        Optional<StatsAnswers.Standings> saved = savedTable(code);
        if (saved.isPresent()) {
            return saved;
        }
        if (store.refreshedAt(FootballRepository.matchesName(code, "FINISHED")).isEmpty()) {
            return Optional.empty();
        }
        String since = tables.seasonFrom(code);   // this season's games only (last season's are kept for the goals model)
        String games = "SELECT %s AS team_id, %s AS gf, %s AS ga FROM games WHERE competition = ? AND status = 'FINISHED' "
                + "AND kickoff_at >= '" + since + "' "
                + "AND home_goals IS NOT NULL AND away_goals IS NOT NULL "
                + "AND (stage IS NULL OR stage IN ('REGULAR_SEASON', 'LEAGUE_STAGE', 'GROUP_STAGE'))";
        List<StatsAnswers.TableRow> rows = db.sql("WITH r AS ("
                + games.formatted("home_team_id", "home_goals", "away_goals") + " UNION ALL "
                + games.formatted("away_team_id", "away_goals", "home_goals") + ") "
                + "SELECT r.team_id, t.name, t.short_name, COUNT(*) AS played, SUM(gf > ga) AS won, SUM(gf = ga) AS draw, "
                + "SUM(gf < ga) AS lost, SUM(CASE WHEN gf > ga THEN 3 WHEN gf = ga THEN 1 ELSE 0 END) AS points, "
                + "SUM(gf) AS goals_for, SUM(ga) AS goals_against, SUM(gf - ga) AS goal_difference "
                + "FROM r LEFT JOIN teams t ON t.id = r.team_id GROUP BY r.team_id "
                + "ORDER BY points DESC, goal_difference DESC, goals_for DESC, t.name").params(Sql.values(code, code)).query(Sql.map(rs ->
                    new StatsAnswers.TableRow(0, new StatsAnswers.TeamName(rs.getLong("team_id"), rs.getString("name"), rs.getString("short_name")),
                            rs.getInt("played"), rs.getInt("won"), rs.getInt("draw"), rs.getInt("lost"), rs.getInt("points"),
                            rs.getInt("goals_for"), rs.getInt("goals_against"), rs.getInt("goal_difference")))).list();
        List<StatsAnswers.TableRow> table = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            table.add(rows.get(i).at(i + 1));
        }
        return Optional.of(new StatsAnswers.Standings(new StatsAnswers.CompetitionName(code, tables.competitionName(code)), true,
                List.of(new StatsAnswers.Standing("TOTAL", table))));
    }

    /** GOAL API's own table for a competition (same shape as above), if one was saved. */
    private Optional<StatsAnswers.Standings> savedTable(String code) {
        List<StatsAnswers.TableRow> table = db.sql("SELECT s.*, t.name, t.short_name FROM standings s "
                + "LEFT JOIN teams t ON t.id = s.team_id WHERE s.competition = ? ORDER BY s.grp, s.position").params(Sql.values(code)).query(Sql.map(rs -> {
                    String name = rs.getString("name");
                    return new StatsAnswers.TableRow(rs.getInt("position"),
                            new StatsAnswers.TeamName(rs.getLong("team_id"), name, rs.getString("short_name") != null ? rs.getString("short_name") : name),
                            rs.getInt("played"), rs.getInt("won"), rs.getInt("draw"), rs.getInt("lost"), rs.getInt("points"),
                            rs.getInt("goals_for"), rs.getInt("goals_against"), rs.getInt("goals_for") - rs.getInt("goals_against"));
                })).list();
        if (table.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new StatsAnswers.Standings(new StatsAnswers.CompetitionName(code, tables.competitionName(code)), null,
                List.of(new StatsAnswers.Standing("TOTAL", table))));
    }
}
