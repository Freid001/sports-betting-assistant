package io.github.freid001.sportsbettingassistant.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.env.Environment;

/** application.yaml's goal-api: GOAL API's address, the live refresh and its limits, the plan's calls, and its league ids. */
@ConfigurationProperties("goal-api")
public record GoalApiProperties(@DefaultValue("https://api.goal-api.com/v1") String baseUrl,
                                @DefaultValue("5") int refreshMinutes,
                                @DefaultValue("20") int maxGames,
                                @DefaultValue("50") int reserveCalls,
                                @DefaultValue("1000") long dailyCalls,
                                Map<String, String> leagues) {

    public GoalApiProperties {
        leagues = leagues == null ? Map.of() : Map.copyOf(leagues);
    }

    /** From any settings (tests: a MockEnvironment). */
    public static GoalApiProperties from(Environment env) {
        return Binder.get(env).bindOrCreate("goal-api", GoalApiProperties.class);
    }

    /** The same with these limits (tests). */
    public GoalApiProperties with(int refreshMinutes, int maxGames, int reserveCalls) {
        return new GoalApiProperties(baseUrl, refreshMinutes, maxGames, reserveCalls, dailyCalls, leagues);
    }
}
