package io.github.freid001.sportsbettingassistant.config;

import java.util.List;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.core.env.Environment;

/**
 * application.yaml's odds-api: The Odds API's address, the plan's credits a month and those kept for bet windows, and
 * the extra markets each bookmaker offers (null: the defaults).
 */
@ConfigurationProperties("odds-api")
public record OddsApiProperties(@DefaultValue("https://api.the-odds-api.com/v4") String baseUrl,
                                @DefaultValue("500") long monthlyCredits,
                                @DefaultValue("20") long reserveCredits,
                                Map<String, String> bookmakers) {

    public static OddsApiProperties from(Environment env) {
        return Binder.get(env).bindOrCreate("odds-api", OddsApiProperties.class);
    }
}
