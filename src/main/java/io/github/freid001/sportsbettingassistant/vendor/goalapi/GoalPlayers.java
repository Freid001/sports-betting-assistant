package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.data;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.playerStats;
import static io.github.freid001.sportsbettingassistant.json.JsonMaps.whole;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * Squads from GOAL API: a team's players and their season so far. Part of {@link GoalStats}.
 */
final class GoalPlayers {

    private final FootballRepository tables;

    GoalPlayers(FootballRepository tables) {
        this.tables = tables;
    }

    /**
     * A team's squad: every player, his position and his season so far (games, goals, shots) (1 call). False if we
     * don't know the team's GOAL API id.
     */
    boolean saveSquad(long teamId, Map<String, Object> body) {
        List<Map<String, Object>> squad = new ArrayList<>();
        for (Map<String, Object> p : data(body)) {
            Long id = whole(p.get("apiId"));
            String name = JsonMaps.text(p.get("name"));
            if (id == null || name == null) {
                continue;
            }
            Map<String, Object> player = new LinkedHashMap<>();
            player.put("id", id);
            player.put("name", name);
            player.put("position", JsonMaps.text(p.get("type")));   // "Forwards", "Midfielders"...
            player.put("games", whole(p.get("matchPlayed")));   // this season so far, for goals per game
            player.put("goals", whole(p.get("goals")));
            player.put("shots", whole(p.get("shotsTotal")));
            player.put("stats", playerStats(p));
            squad.add(player);
        }
        tables.saveSquad(teamId, JsonMaps.write(Map.of("squad", squad)));
        return true;
    }

}
