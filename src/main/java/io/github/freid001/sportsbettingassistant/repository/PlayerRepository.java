package io.github.freid001.sportsbettingassistant.repository;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/**
 * One identity per player. GOAL API numbers a player one way in a team's squad list ('goal': its apiId) and another
 * in its top-scorer lists ('goal-scorer': its playerKey): each is a row in player_sources pointing at one players row.
 * A new id is matched to a player once, by name within his team; by id from then on.
 * <p>
 * His team's details (shirt, captain, injured, the team GOAL API files him under) are in team_players, his season
 * stats one row per stat in player_season_stats.
 */
@Repository
public class PlayerRepository {

    /**
     * player_sources.source: GOAL API's player id (apiId in a squad; in a scorer table it's the row's playerKey: the
     * same number for the same player), and the scorer tables' playerKey as before (GOAL_SCORER: kept as well).
     */
    public static final String GOAL = "goal", GOAL_SCORER = "goal-scorer";

    /** GOAL API's player fields that aren't season numbers: kept as columns, not stats. */
    static final Set<String> NOT_STATS = Set.of("number", "age", "isCaptain", "injured", "filedUnder", "image");

    private final Store store;
    private final JdbcClient db;   // the SQL (Sql: values stored as before)

    public PlayerRepository(Store store) {
        this.store = store;
        this.db = JdbcClient.create(store.dataSource());
    }

    /** The player an API's id is for, if it's been linked. */
    public Optional<Long> player(String source, String sourceId) {
        return Sql.first(db.sql("SELECT player_id FROM player_sources WHERE source = ? AND source_id = ?").params(Sql.values(source, sourceId)).query(Sql.map(rs -> rs.getLong(1))).list());
    }

    /** Links an API's id to a player we know. */
    public void linkTo(String source, String sourceId, long playerId) {
        db.sql("INSERT OR REPLACE INTO player_sources (source, source_id, player_id) VALUES (?, ?, ?)").params(Sql.values(source, sourceId, playerId)).update();
    }

    /**
     * A scorer table's player: GOAL API's playerKey is his player id (his squad entry's apiId), so he's the player
     * with that id, else the one this key was linked to before, else a new player: never matched by name (two
     * D. Ballards). Linked by both from then on.
     */
    public long scorer(String playerKey, String name) {
        return store.connected(() -> {   // (the connection held for all of it: no other thread in between)
            long id = player(GOAL, playerKey).or(() -> player(GOAL_SCORER, playerKey)).orElseGet(() -> {
                db.sql("INSERT INTO players (name) VALUES (?)").params(Sql.values(name)).update();
                return Sql.first(db.sql("SELECT last_insert_rowid()").query(Sql.map(rs -> rs.getLong(1))).list()).orElseThrow();
            });
            linkTo(GOAL, playerKey, id);
            linkTo(GOAL_SCORER, playerKey, id);
            return id;
        });
    }

    /**
     * The player an API's id is for: the one it's linked to, else his team's player with the same name that this
     * source hasn't got another id for (in the team's squad or its scorers), else a new player. Then linked.
     */
    public long link(String source, String sourceId, Long teamId, String name) {
        return store.connected(() -> {   // (the connection held for all of it: no other thread in between)
            Optional<Long> linked = player(source, sourceId);
            if (linked.isPresent()) {
                return linked.get();
            }
            long[] id = {0};
            store.transaction(() -> {
                String want = FootballRepository.plainName(name);
                List<Object[]> team = teamId == null ? List.of() : db.sql("SELECT p.id, p.name FROM players p WHERE "
                        + "(EXISTS (SELECT 1 FROM team_players t WHERE t.player_id = p.id AND t.team_id = ?) "
                        + "OR EXISTS (SELECT 1 FROM scorers s WHERE s.player_id = p.id AND s.team_id = ?)) "
                        + "AND NOT EXISTS (SELECT 1 FROM player_sources x WHERE x.player_id = p.id AND x.source = ?)").params(Sql.values(teamId, teamId, source)).query(Sql.map(rs -> new Object[] {rs.getLong(1), rs.getString(2)})).list();
                id[0] = team.stream().filter(p -> GoalStats.sameName(want, FootballRepository.plainName((String) p[1])))
                        .map(p -> (Long) p[0]).findFirst().orElseGet(() -> {
                            db.sql("INSERT INTO players (name) VALUES (?)").params(Sql.values(name)).update();
                            return Sql.first(db.sql("SELECT last_insert_rowid()").query(Sql.map(rs -> rs.getLong(1))).list()).orElseThrow();
                        });
                db.sql("INSERT OR REPLACE INTO player_sources (source, source_id, player_id) VALUES (?, ?, ?)").params(Sql.values(source, sourceId, id[0])).update();
            });
            return id[0];
        });
    }

    /**
     * Saves who a player is and his season at a team, from GOAL API's fields as GoalShapes.playerStats gives them
     * (text): position, age and photo on the player; shirt, captain, injured and the team he's filed under on his
     * team; every number as a stat (replacing his stats at that team).
     */
    public void saveAtTeam(long teamId, long playerId, String name, String position, Map<String, Object> stats,
                           boolean lookedUp) {
        Map<String, Object> st = stats == null ? Map.of() : stats;
        store.transaction(() -> {
            db.sql("UPDATE players SET name = ?, position = COALESCE(?, position), age = COALESCE(?, age), "
                    + "image = COALESCE(?, image) WHERE id = ?").params(Sql.values(name, position, whole(st.get("age")), JsonMaps.text(st.get("image")),
                    playerId)).update();
            db.sql("INSERT OR REPLACE INTO team_players (team_id, player_id, shirt, captain, injured, filed_under, looked_up) "
                    + "VALUES (?, ?, ?, ?, ?, ?, ?)").params(Sql.values(teamId, playerId, whole(st.get("number")), yes(st.get("isCaptain")),
                    yes(st.get("injured")), JsonMaps.text(st.get("filedUnder")), lookedUp ? 1 : 0)).update();
            db.sql("DELETE FROM player_season_stats WHERE player_id = ? AND team_id = ?").params(Sql.values(playerId, teamId)).update();
            st.forEach((k, v) -> {
                Double n = number(v);
                if (!NOT_STATS.contains(k) && n != null) {
                    db.sql("INSERT INTO player_season_stats (player_id, team_id, stat, value) VALUES (?, ?, ?, ?)").params(Sql.values(playerId, teamId, k, n)).update();
                }
            });
        });
    }

    /**
     * A team's players as the pages read them: [{id, name, position, games, goals, shots, stats}] by name, stats as
     * GOAL API gave them (text: numbers, plus number, age, isCaptain, injured, filedUnder, image).
     */
    public List<StatsAnswers.SquadPlayer> squad(long teamId) {
        List<Map<String, Object>> list = db.sql("SELECT p.id, p.name, p.position, p.age, p.image, t.shirt, t.captain, "
                + "t.injured, t.filed_under FROM team_players t JOIN players p ON p.id = t.player_id WHERE t.team_id = ? "
                + "ORDER BY p.name").params(Sql.values(teamId)).query(Sql.map(rs -> {
                    Map<String, Object> p = new LinkedHashMap<>();
                    p.put("id", rs.getLong("id"));
                    p.put("name", rs.getString("name"));
                    p.put("position", rs.getString("position"));
                    Map<String, Object> st = new LinkedHashMap<>();
                    putText(st, "number", Store.longOrNull(rs, "shirt"));
                    putText(st, "age", Store.longOrNull(rs, "age"));
                    Long captain = Store.longOrNull(rs, "captain"), injured = Store.longOrNull(rs, "injured");
                    if (captain != null) {
                        st.put("isCaptain", captain == 1 ? "true" : "false");
                    }
                    if (injured != null) {
                        st.put("injured", injured == 1 ? "Yes" : "No");
                    }
                    putText(st, "filedUnder", rs.getString("filed_under"));
                    putText(st, "image", rs.getString("image"));
                    p.put("stats", st);
                    return p;
                })).list();
        for (Map<String, Object> p : list) {
            @SuppressWarnings("unchecked")
            Map<String, Object> st = (Map<String, Object>) p.get("stats");
            db.sql("SELECT stat, value FROM player_season_stats WHERE player_id = ? AND team_id = ? ORDER BY stat").params(Sql.values(p.get("id"), teamId)).query(Sql.map(rs -> {
                st.put(rs.getString(1), text(rs.getDouble(2)));
                return null;
            })).list();
        }
        List<StatsAnswers.SquadPlayer> out = new ArrayList<>();
        for (Map<String, Object> p : list) {
            @SuppressWarnings("unchecked")
            Map<String, Object> st = (Map<String, Object>) p.get("stats");
            Map<String, String> stats = new LinkedHashMap<>();
            st.forEach((k, v) -> stats.put(k, String.valueOf(v)));
            out.add(new StatsAnswers.SquadPlayer((Long) p.get("id"), (String) p.get("name"), (String) p.get("position"), stats,
                    whole(st.get("matchPlayed")), whole(st.get("goals")), whole(st.get("shotsTotal"))));
        }
        return out;
    }

    private static void putText(Map<String, Object> m, String k, Object v) {
        if (v != null) {
            m.put(k, String.valueOf(v));
        }
    }

    /** A stat as GOAL API wrote it: "12", "7.25". */
    static String text(double v) {
        return v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf((long) v) : String.valueOf(v);
    }

    static Double number(Object o) {
        try {
            String s = JsonMaps.text(o);
            return s == null || s.isBlank() ? null : Double.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static Long whole(Object o) {
        Double d = number(o);
        return d == null ? null : Math.round(d);
    }

    /** "Yes" / "true" / "1" as 1, "No" / "false" / "0" as 0, else null. */
    static Integer yes(Object o) {
        String s = JsonMaps.text(o);
        if (s == null || s.isBlank()) {
            return null;
        }
        return s.trim().matches("(?i)yes|true|1") ? 1 : 0;
    }
}
