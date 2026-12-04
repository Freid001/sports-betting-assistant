package io.github.freid001.sportsbettingassistant.repository;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;
import io.github.freid001.sportsbettingassistant.model.TeamNames;

/**
 * Head to head: a game's previous meetings (head_to_head, head_to_head_games), each meeting's teams as the game's two
 * teams. Part of {@link FootballRepository}.
 */
final class HeadToHeadTables {

    private final Store store;
    private final JdbcClient db;
    private final Function<Long, Optional<long[]>> matchTeams;   // a game's home and away team ids

    HeadToHeadTables(Store store, JdbcClient db, Function<Long, Optional<long[]>> matchTeams) {
        this.store = store;
        this.db = db;
        this.matchTeams = matchTeams;
    }

    /**
     * Saves head to head for a game ({"aggregates":{...},"matches":[...]}): the totals and the last few meetings,
     * each meeting's teams as this game's two teams (GOAL API names them its own way).
     */
    void save(long gameId, String apiJson) {
        Map<String, Object> body = JsonMaps.parse(apiJson);
        Map<String, Object> agg = JsonMaps.map(body.get("aggregates"));
        long[] teams = matchTeams.apply(gameId).orElse(null);
        store.transaction(() -> {
            db.sql("DELETE FROM head_to_head_games WHERE game_id = ?").params(Sql.values(gameId)).update();
            db.sql("INSERT OR REPLACE INTO head_to_head (game_id, number_of_matches, total_goals, fetched_at) "
                    + "VALUES (?, ?, ?, ?)").params(Sql.values(gameId, FootballRepository.whole(agg.get("numberOfMatches")), FootballRepository.whole(agg.get("totalGoals")), Instant.now())).update();
            int position = 0;
            for (Map<String, Object> m : JsonMaps.maps(body.get("matches"))) {
                Long home = teams == null ? null : which(teams, shortName(JsonMaps.map(m.get("homeTeam"))));
                Long away = home == null ? null : home == teams[0] ? teams[1] : teams[0];
                if (home == null) {
                    continue;   // neither of the two teams by that name
                }
                Map<String, Object> ft = JsonMaps.map(JsonMaps.map(m.get("score")).get("fullTime"));
                db.sql("INSERT INTO head_to_head_games (game_id, position, played_at, competition_name, home_team_id, "
                        + "away_team_id, home_goals, away_goals) VALUES (?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(gameId, position++,
                        JsonMaps.text(m.get("utcDate")), JsonMaps.text(JsonMaps.map(m.get("competition")).get("name")), home, away,
                        FootballRepository.whole(ft.get("home")), FootballRepository.whole(ft.get("away")))).update();
            }
        });
    }

    /** Which of a game's two teams a name is (the more alike), or null if it's like neither. */
    private Long which(long[] teams, String name) {
        int best = 0;
        Long out = null;
        for (long t : teams) {
            int score = Sql.first(db.sql("SELECT name, short_name, tla FROM teams WHERE id = ?").params(Sql.values(t)).query(Sql.map(rs -> Math.max(
                    Math.max(TeamNames.similar(name, rs.getString(1)),
                            TeamNames.similar(name, rs.getString(2))),
                    name != null && name.equalsIgnoreCase(rs.getString(3)) ? 3 : 0))).list()).orElse(0);
            if (score > best) {
                best = score;
                out = t;
            }
        }
        return out;
    }

    /** When head to head was last fetched for a game, if it has been. */
    Optional<Instant> savedAt(long gameId) {
        return Sql.first(db.sql("SELECT fetched_at FROM head_to_head WHERE game_id = ?").params(Sql.values(gameId)).query(Sql.map(rs -> Store.instant(rs.getString(1)))).list());
    }

    /** Head to head for a game, as the match page reads it (the totals and the last few meetings), if saved. */
    Optional<StatsAnswers.HeadToHead> read(long gameId) {
        return Sql.first(db.sql("SELECT * FROM head_to_head WHERE game_id = ?").params(Sql.values(gameId)).query(Sql.map(rs ->
                new StatsAnswers.Aggregates(Store.longOrNull(rs, "number_of_matches"), Store.longOrNull(rs, "total_goals")))).list())
                .map(agg -> new StatsAnswers.HeadToHead(agg, db.sql("SELECT m.*, COALESCE(h.short_name, h.name) AS home, "
                    + "COALESCE(a.short_name, a.name) AS away FROM head_to_head_games m LEFT JOIN teams h ON h.id = m.home_team_id "
                    + "LEFT JOIN teams a ON a.id = m.away_team_id WHERE m.game_id = ? ORDER BY m.position").params(Sql.values(gameId)).query(Sql.map(rs ->
                    new StatsAnswers.Meeting(rs.getString("played_at"), "FINISHED", new StatsAnswers.NameOnly(rs.getString("competition_name")),
                            new StatsAnswers.MeetingTeam(rs.getString("home"), Store.longOrNull(rs, "home_team_id")),
                            new StatsAnswers.MeetingTeam(rs.getString("away"), Store.longOrNull(rs, "away_team_id")),
                            new StatsAnswers.Score(new StatsAnswers.Goals(Store.longOrNull(rs, "home_goals"), Store.longOrNull(rs, "away_goals")), null)))).list()));
    }

    private static String shortName(Map<String, Object> team) {
        String s = JsonMaps.text(team.get("shortName"));
        return s != null ? s : JsonMaps.text(team.get("name"));
    }
}
