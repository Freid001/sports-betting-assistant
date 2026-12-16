package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import io.github.freid001.sportsbettingassistant.model.odds.OddsIds;

/**
 * The Odds API's paths and parameters for OddsEndpoints: each method one call through the guarded client. In Spring
 * Boot, Steward wraps this bean, so what's injected as OddsEndpoints is checked, counted and logged.
 */
@Component
public class OddsCalls implements OddsEndpoints {

    private final OddsApiClient client;

    public OddsCalls(OddsApiClient client) {
        this.client = client;
    }

    @Override
    public ResponseEntity<String> sports() {
        return client.get("/sports", Map.of());
    }

    @Override
    public ResponseEntity<String> events(String sport, String from, String to) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("dateFormat", "iso");
        params.put("commenceTimeFrom", from);
        params.put("commenceTimeTo", to);
        return client.get("/sports/" + OddsIds.safe(sport) + "/events", params);
    }

    @Override
    public ResponseEntity<String> odds(String sport, String markets, String bookmakers, int days) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Map<String, String> params = priced(markets, bookmakers);
        params.put("commenceTimeFrom", now.toString());
        params.put("commenceTimeTo", now.plus(days, ChronoUnit.DAYS).toString());
        return client.get("/sports/" + OddsIds.safe(sport) + "/odds", params);
    }

    @Override
    public ResponseEntity<String> eventOdds(String sport, String event, String markets, String bookmaker) {
        return client.get("/sports/" + OddsIds.safe(sport) + "/events/" + OddsIds.safe(event) + "/odds", priced(markets, bookmaker));
    }

    @Override
    public ResponseEntity<String> markets(String sport, String event, String regions) {
        return client.get("/sports/" + OddsIds.safe(sport) + "/events/" + OddsIds.safe(event) + "/markets", Map.of("regions", regions));
    }

    private static Map<String, String> priced(String markets, String bookmakers) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("markets", markets);
        params.put("bookmakers", bookmakers);
        params.put("oddsFormat", "decimal");
        params.put("dateFormat", "iso");
        return params;
    }
}
