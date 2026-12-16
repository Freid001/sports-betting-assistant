package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * GOAL API's paths and parameters for GoalEndpoints: each method one call through the guarded client. In Spring Boot,
 * Steward wraps this bean, so what's injected as GoalEndpoints is checked, saved and logged.
 */
@Component
public class GoalCalls implements GoalEndpoints {

    private static final ZoneId UK = ZoneId.of("Europe/London");
    private final GoalApiClient api;

    public GoalCalls(GoalApiClient api) {
        this.api = api;
    }

    @Override public Map<String, Object> teams(String league) { return teams(api, league); }
    @Override public Map<String, Object> fixtures(String league) { return fixtures(api, league); }

    static Map<String, Object> teams(GoalApiClient api, String code) {
        return api.getJson("/leagues/" + GoalShapes.league(code) + "/teams", Map.of("limit", String.valueOf(GoalStats.PAGE)));
    }

    static Map<String, Object> fixtures(GoalApiClient api, String code) {
        LocalDate today = LocalDate.now(UK);
        return api.getJson("/leagues/" + GoalShapes.league(code) + "/fixtures", Map.of(
                "from", today.toString(), "to", today.plusDays(30).toString(), "limit", String.valueOf(GoalStats.PAGE)));
    }
}
