package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * GOAL API's paths and parameters for GoalEndpoints: each method one call through the guarded client. In Spring Boot,
 * Steward wraps this bean, so what's injected as GoalEndpoints is checked, saved and logged.
 */
@Component
public class GoalCalls implements GoalEndpoints {

    private static final ZoneId UK = ZoneId.of("Europe/London");
    private final GoalApiClient api;
    private final FootballRepository tables;

    public GoalCalls(GoalApiClient api, FootballRepository tables) {
        this.api = api;
        this.tables = tables;
    }

    @Override public Map<String, Object> teams(String league) { return teams(api, league); }
    @Override public Map<String, Object> fixtures(String league) { return fixtures(api, league); }
    @Override public Map<String, Object> table(String league) { return api.getJson("/leagues/" + GoalShapes.league(league) + "/standings", Map.of()); }
    @Override public Map<String, Object> scorers(String league) { return api.getJson("/leagues/" + GoalShapes.league(league) + "/top-scorers", Map.of()); }

    /** A page of this season's results, newest first (page 1: the newest 100). */
    @Override
    public Map<String, Object> results(String league, int page) {
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/results",
                Map.of("limit", String.valueOf(GoalStats.PAGE), "offset", String.valueOf((page - 1) * GoalStats.PAGE)));
    }

    /** A team's players and their season so far; only teams GOAL API knows are listed (RefreshLists). */
    @Override
    public Map<String, Object> squad(long team) {
        String goalId = tables.goalId(team).orElseThrow(() -> new IllegalStateException("GOAL API doesn't know team " + team));
        return api.getJson("/teams/" + goalId + "/players", Map.of("limit", String.valueOf(GoalStats.PAGE)));
    }

    static Map<String, Object> teams(GoalApiClient api, String code) {
        return api.getJson("/leagues/" + GoalShapes.league(code) + "/teams", Map.of("limit", String.valueOf(GoalStats.PAGE)));
    }

    static Map<String, Object> fixtures(GoalApiClient api, String code) {
        LocalDate today = LocalDate.now(UK);
        return api.getJson("/leagues/" + GoalShapes.league(code) + "/fixtures", Map.of(
                "from", today.toString(), "to", today.plusDays(30).toString(), "limit", String.valueOf(GoalStats.PAGE)));
    }
}
