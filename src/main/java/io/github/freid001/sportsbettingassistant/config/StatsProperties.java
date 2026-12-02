package io.github.freid001.sportsbettingassistant.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.env.Environment;

/** application.yaml's stats: what Refresh Matches gets (null leagues: the defaults). */
@ConfigurationProperties("stats")
public record StatsProperties(@DefaultValue("true") boolean leagueScorers,
                              @DefaultValue("false") boolean otherLeagues,
                              List<String> leagues) {

    public static StatsProperties from(Environment env) {
        return Binder.get(env).bindOrCreate("stats", StatsProperties.class);
    }

    /** The same with league-scorers as given (tests). */
    public StatsProperties withLeagueScorers(boolean leagueScorers) {
        return new StatsProperties(leagueScorers, otherLeagues, leagues);
    }
}
