package io.github.freid001.sportsbettingassistant.repository;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;

/**
 * Squads: each team's players and their season (team_players, player_season_stats), and top scorers GOAL API files
 * under another team, added when found. Part of {@link FootballRepository}.
 */
final class SquadTables {

    private final Store store;
    private final JdbcClient db;
    private final PlayerRepository players;

    SquadTables(Store store, JdbcClient db, PlayerRepository players) {
        this.store = store;
        this.db = db;
        this.players = players;
    }

    /**
     * Player lookups (see addToSquad); v2: another team's numbers are no longer kept as his club season; v3: a name
     * matched by its initial alone at another club is no one (migration 10 cleared the ones looked up before).
     */
    private static final String LOOKUP = "player-lookup-v3/";

    /**
     * Saves a /teams/{id} answer's squad: every player, his position and season (replaces that team's squad, but keeps
     * the players we found elsewhere in GOAL API, see addToSquad; one the squad now lists is the same player).
     */
    void saveSquad(long teamId, String apiJson) {
        Map<String, Object> body = JsonMaps.parse(apiJson);
        store.transaction(() -> {
            db.sql("DELETE FROM player_season_stats WHERE team_id = ? AND player_id IN "
                    + "(SELECT player_id FROM team_players WHERE team_id = ? AND looked_up = 0)").params(Sql.values(teamId, teamId)).update();
            db.sql("DELETE FROM team_players WHERE team_id = ? AND looked_up = 0").params(Sql.values(teamId)).update();
            for (Map<String, Object> p : JsonMaps.maps(body.get("squad"))) {
                long apiId = JsonMaps.number(p.get("id"));
                String name = JsonMaps.text(p.get("name"));
                if (apiId < 0 || name == null) {
                    continue;
                }
                long id = players.link(PlayerRepository.GOAL, String.valueOf(apiId), teamId, name);
                players.saveAtTeam(teamId, id, name, FootballRepository.position(p), JsonMaps.map(p.get("stats")), false);
            }
            store.markRefreshed("squad/" + teamId, Instant.now());
            store.markRefreshed("squad-photos/" + teamId, Instant.now());
        });
    }

    /** A team's squad by name, if saved (id: our player id). */
    Optional<List<StatsAnswers.SquadPlayer>> squad(long teamId) {
        if (store.refreshedAt("squad/" + teamId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(players.squad(teamId));
    }

    /**
     * Top scorers (in the saved scorer lists) of these teams who aren't in their team's saved squad: GOAL API files
     * some players (often internationals, e.g. Cole Palmer under England) under another team. [{teamId, teamName,
     * name}], skipping ones looked up in the last 3 days (since the squad was last saved).
     */
    List<Map<String, Object>> scorersMissingFromSquads(List<Long> teamIds) {
        List<Map<String, Object>> out = new ArrayList<>();
        Instant recently = Instant.now().minus(Duration.ofDays(3));
        for (long teamId : teamIds) {
            if (store.refreshedAt("squad/" + teamId).isEmpty()) {
                continue;
            }
            Instant saved = store.refreshedAt("squad/" + teamId).orElse(Instant.EPOCH);
            String teamName = Sql.first(db.sql("SELECT name FROM teams WHERE id = ?").params(Sql.values(teamId)).query(Sql.map(rs -> rs.getString(1))).list()).orElse(null);
            for (String[] who : db.sql("SELECT DISTINCT p.name, (SELECT x.source_id FROM player_sources x WHERE "
                    + "x.player_id = p.id AND x.source = 'goal' LIMIT 1) FROM scorers s JOIN players p ON p.id = s.player_id "
                    + "WHERE s.team_id = ? AND NOT EXISTS (SELECT 1 FROM team_players t WHERE t.team_id = s.team_id "
                    + "AND t.player_id = s.player_id)").params(Sql.values(teamId)).query(Sql.map(rs -> new String[] {rs.getString(1), rs.getString(2)})).list()) {
                String name = who[0];
                boolean looked = store.refreshedAt(lookupName(teamId, name))
                        .map(t -> t.isAfter(recently) && !t.isBefore(saved)).orElse(false);
                if (!looked) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("teamId", teamId);
                    m.put("teamName", teamName);
                    m.put("name", name);
                    m.put("apiId", who[1]);   // GOAL API's player id for him (the scorer table's playerKey): the look-up's
                    out.add(m);
                }
            }
        }
        return out;
    }

    /**
     * Adds a player found elsewhere in GOAL API to a team's saved squad (position, season stats if they're his club
     * season), and notes that he was looked up (found or not) so he isn't looked up again for 3 days.
     */
    void addToSquad(long teamId, String scorerName, Map<String, Object> player) {
        store.transaction(() -> {
            if (player != null) {
                long id = players.link(PlayerRepository.GOAL, String.valueOf(JsonMaps.number(player.get("id"))), teamId, scorerName);
                players.saveAtTeam(teamId, id, scorerName, JsonMaps.text(player.get("position")), JsonMaps.map(player.get("stats")), true);
            }
            store.markRefreshed(lookupName(teamId, scorerName), Instant.now());
        });
    }

    static String lookupName(long teamId, String name) {
        return LOOKUP + teamId + "/" + FootballRepository.plainName(name);
    }

    /** When a team's squad was last saved with its players' games and goals (older squads count as not saved). */
    Optional<Instant> squadSavedAt(long teamId) {
        return store.refreshedAt("squad-photos/" + teamId);
    }
}
