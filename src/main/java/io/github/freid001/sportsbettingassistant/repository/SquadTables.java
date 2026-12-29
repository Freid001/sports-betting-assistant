package io.github.freid001.sportsbettingassistant.repository;

import java.time.Instant;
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
     * Saves a /teams/{id} answer's squad: every player, his position and season (replaces that team's squad, but keeps
     * the players an older version looked up elsewhere in GOAL API: looked_up = 1).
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

    /** When a team's squad was last saved with its players' games and goals (older squads count as not saved). */
    Optional<Instant> squadSavedAt(long teamId) {
        return store.refreshedAt("squad-photos/" + teamId);
    }
}
