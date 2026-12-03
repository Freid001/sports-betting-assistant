package io.github.freid001.sportsbettingassistant.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.env.Environment;

/** application.yaml's football: the tournaments on the Football page (The Odds API keys without "soccer_"). */
@ConfigurationProperties("football")
public record FootballProperties(List<String> tournaments) {

    public FootballProperties {
        tournaments = tournaments == null ? List.of() : List.copyOf(tournaments);
    }

    public static FootballProperties from(Environment env) {
        return Binder.get(env).bindOrCreate("football", FootballProperties.class);
    }
}
