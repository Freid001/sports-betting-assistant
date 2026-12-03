package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.data;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.playerStats;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.whole;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * Squads from GOAL API: a team's players and their season so far, and top scorers it files under another team
 * (found by name). Part of {@link GoalStats}.
 */
final class GoalPlayers {

    /** One GOAL API call (its usage noted): path and parameters in, the answer out. */
    interface Calls {
        Map<String, Object> get(String path, Map<String, String> params);
    }

    private final Calls calls;
    private final FootballRepository tables;

    GoalPlayers(Calls calls, FootballRepository tables) {
        this.calls = calls;
        this.tables = tables;
    }

    /**
     * A team's squad: every player, his position and his season so far (games, goals, shots) (1 call). False if we
     * don't know the team's GOAL API id.
     */
    boolean saveSquad(long teamId) {
        Optional<String> goalId = tables.goalId(teamId);
        if (goalId.isEmpty()) {
            return false;
        }
        List<Map<String, Object>> squad = new ArrayList<>();
        for (Map<String, Object> p : data(calls.get("/teams/" + goalId.get() + "/players", Map.of("limit", String.valueOf(GoalStats.PAGE))))) {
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

    /**
     * The same, but with GOAL API's player id for him (apiId: the scorer table's playerKey): of the search's results,
     * only the one with that id is him (never another with his name or initial); none: nobody.
     */
    boolean findPlayer(long teamId, String teamName, String name, String apiId) {
        String want = FootballRepository.plainName(name), club = FootballRepository.plainName(teamName);
        // the search takes plain letters only (no accents: "Z. Tripić" is refused), and an initial ("Z. Tripic")
        // finds nothing, so a name with one is looked up by surname
        String[] parts = want.split(" ");
        boolean initial = parts.length > 1 && parts[0].matches("[a-z]\\.?");
        String query = (initial ? want.substring(want.indexOf(' ') + 1) : want).replaceAll("[^a-z0-9' -]", " ").trim();
        if (query.isEmpty()) {
            tables.addToSquad(teamId, name, null);
            return false;
        }
        List<Map<String, Object>> found = data(calls.get("/players/search", Map.of("q", query)));
        Map<String, Object> best = null;
        for (Map<String, Object> p : found) {
            if (apiId != null && !apiId.isBlank()) {   // his id: exactly him, whatever the name says
                if (apiId.equals(String.valueOf(whole(p.get("apiId"))))) {
                    best = p;
                    break;
                }
                continue;
            }
            if (!GoalStats.sameName(want, FootballRepository.plainName(JsonMaps.text(p.get("name"))))) {
                continue;
            }
            String team = FootballRepository.plainName(JsonMaps.text(JsonMaps.map(p.get("team")).get("name")));
            if (best == null || (!club.isEmpty() && (team.contains(club) || club.contains(team)))) {
                best = p;
            }
        }
        Map<String, Object> player = null;
        Long id = best == null ? null : whole(best.get("apiId"));
        String bestTeam = best == null ? "" : FootballRepository.plainName(JsonMaps.text(JsonMaps.map(best.get("team")).get("name")));
        boolean bestAtClub = !club.isEmpty() && !bestTeam.isEmpty() && (bestTeam.contains(club) || club.contains(bestTeam));
        if (id != null && apiId == null && !bestAtClub && !want.equals(FootballRepository.plainName(JsonMaps.text(best.get("name"))))) {
            // only his initial matches, and at another club: not him (the scorer table's "D. Ballard" of Leyton Orient,
            // Dom, isn't Daniel Ballard of Northern Ireland), so nobody
            id = null;
        }
        if (id != null) {
            String team = bestTeam;
            boolean atClub = bestAtClub;
            player = new LinkedHashMap<>();
            player.put("id", id);
            player.put("name", name);   // the scorer list's spelling, so the page matches him
            player.put("position", JsonMaps.text(best.get("type")));
            Map<String, Object> stats = playerStats(best);
            if (atClub) {
                player.put("games", whole(best.get("matchPlayed")));
                player.put("goals", whole(best.get("goals")));
                player.put("shots", whole(best.get("shotsTotal")));
            } else {
                // filed under another team (e.g. England): those numbers are his games for them, not his club season
                // (Morgan Rogers: 7 games, 1 shot for England, 5 goals for Chelsea), so keep only who he is
                stats.keySet().retainAll(Set.of("number", "age", "isCaptain", "injured", "filedUnder", "image"));
            }
            player.put("stats", stats);
        }
        tables.addToSquad(teamId, name, player);
        return player != null;
    }
}
