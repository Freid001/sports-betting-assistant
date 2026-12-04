package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.odds.Bookmaker;
import io.github.freid001.sportsbettingassistant.model.odds.Market;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswer;
import io.github.freid001.sportsbettingassistant.model.odds.OddsIds;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.model.odds.Price;
import io.github.freid001.sportsbettingassistant.model.odds.Quota;

/**
 * The Odds API as an {@link OddsProvider}: the only place that knows its paths, parameters, field names
 * ({@code commence_time}, {@code bookmakers}, {@code outcomes}...) and quota headers. Everything it answers is in our
 * records. A price that isn't decimal odds above 1 is left out.
 */
@Component
public class TheOddsApiOdds implements OddsProvider {

    private final OddsApiClient client;

    public TheOddsApiOdds(OddsApiClient client) {
        this.client = client;
    }

    @Override
    public String name() {
        return "The Odds API";
    }

    @Override
    public boolean ready() {
        return client.hasKey();
    }

    /** Credits start again on the 1st of each month (UTC). */
    @Override
    public Instant resetsAt() {
        return YearMonth.now(ZoneOffset.UTC).plusMonths(1).atDay(1).atStartOfDay(ZoneOffset.UTC).toInstant();
    }

    @Override
    public OddsAnswer<Set<String>> activeSports() {
        ResponseEntity<String> res = call("/sports", Map.of());
        Set<String> keys = new LinkedHashSet<>();
        for (Map<String, Object> s : JsonMaps.maps(JsonMaps.parse("{\"s\":" + body(res) + "}").get("s"))) {
            String key = JsonMaps.text(s.get("key"));
            if (key != null) {
                keys.add(key);
            }
        }
        return new OddsAnswer<>(keys, quota(res));
    }

    @Override
    public OddsAnswer<List<Match>> listMatches(String sport, Instant from, Instant to) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("dateFormat", "iso");
        params.put("commenceTimeFrom", from.toString());
        params.put("commenceTimeTo", to.toString());
        ResponseEntity<String> res = call("/sports/" + OddsIds.safe(sport) + "/events", params);
        return new OddsAnswer<>(matches(body(res), sport), quota(res));
    }

    @Override
    public OddsAnswer<List<Match>> matchOdds(String sport, List<String> markets, List<String> bookmakers, Instant from,
                                             Instant to) {
        Map<String, String> params = priced(markets, String.join(",", bookmakers));
        params.put("commenceTimeFrom", from.toString());
        params.put("commenceTimeTo", to.toString());
        ResponseEntity<String> res = call("/sports/" + OddsIds.safe(sport) + "/odds", params);
        return new OddsAnswer<>(matches(body(res), sport), quota(res));
    }

    @Override
    public OddsAnswer<Match> eventOdds(String sport, String eventId, List<String> markets, String bookmaker) {
        ResponseEntity<String> res = call("/sports/" + OddsIds.safe(sport) + "/events/" + OddsIds.safe(eventId) + "/odds",
                priced(markets, bookmaker));
        return new OddsAnswer<>(match(res.getBody(), sport, eventId), quota(res));
    }

    @Override
    public OddsAnswer<Match> availableMarkets(String sport, String eventId, String regions) {
        ResponseEntity<String> res = call("/sports/" + OddsIds.safe(sport) + "/events/" + OddsIds.safe(eventId) + "/markets",
                Map.of("regions", regions));
        return new OddsAnswer<>(match(res.getBody(), sport, eventId), quota(res));
    }

    @Override
    public Quota quota() {
        return quota(call("/sports", Map.of()));
    }

    // ---------------------------------------------------------------- The Odds API's answers into our records

    /** The Odds API's array of events (its JSON), as our matches. */
    public static List<Match> matches(String json, String sport) {
        List<Match> out = new ArrayList<>();
        for (Map<String, Object> e : JsonMaps.maps(JsonMaps.parse("{\"e\":" + (json == null || json.isBlank() ? "[]" : json) + "}").get("e"))) {
            if (JsonMaps.text(e.get("id")) != null) {
                out.add(match(e, sport));
            }
        }
        return out;
    }

    /** One event (its JSON) as our match; {@code eventId} if the answer doesn't say. */
    public static Match match(String json, String sport, String eventId) {
        Map<String, Object> e = new LinkedHashMap<>(JsonMaps.parse(json == null || json.isBlank() ? "{}" : json));
        if (JsonMaps.text(e.get("id")) == null) {
            e.put("id", eventId);
        }
        return match(e, sport);
    }

    private static Match match(Map<String, Object> e, String sport) {
        String sportKey = JsonMaps.text(e.get("sport_key"));
        List<Bookmaker> books = new ArrayList<>();
        for (Map<String, Object> b : JsonMaps.maps(e.get("bookmakers"))) {
            String key = JsonMaps.text(b.get("key"));
            if (key == null) {
                continue;
            }
            List<Market> markets = new ArrayList<>();
            for (Map<String, Object> m : JsonMaps.maps(b.get("markets"))) {
                String marketKey = JsonMaps.text(m.get("key"));
                if (marketKey == null) {
                    continue;
                }
                List<Price> prices = new ArrayList<>();
                for (Map<String, Object> o : JsonMaps.maps(m.get("outcomes"))) {
                    Double price = decimal(o.get("price"));
                    String name = JsonMaps.text(o.get("name"));
                    if (Price.valid(price) && name != null && !name.isBlank()) {
                        prices.add(new Price(name, JsonMaps.text(o.get("description")), decimal(o.get("point")), price));
                    }
                }
                markets.add(new Market(marketKey, JsonMaps.text(m.get("last_update")), prices));
            }
            books.add(new Bookmaker(key, JsonMaps.text(b.get("title")), markets));
        }
        return new Match(JsonMaps.text(e.get("id")), sportKey == null ? sport : sportKey, JsonMaps.text(e.get("sport_title")),
                JsonMaps.text(e.get("commence_time")), JsonMaps.text(e.get("home_team")), JsonMaps.text(e.get("away_team")), books);
    }

    /** The credits left, used and spent by this call, from The Odds API's headers. */
    static Quota quota(ResponseEntity<String> res) {
        return new Quota(longOrNull(res.getHeaders().getFirst("x-requests-remaining")),
                longOrNull(res.getHeaders().getFirst("x-requests-used")),
                longOrNull(res.getHeaders().getFirst("x-requests-last")) == null ? null
                        : longOrNull(res.getHeaders().getFirst("x-requests-last")).intValue());
    }

    // ---------------------------------------------------------------- calls

    private static Map<String, String> priced(List<String> markets, String bookmakers) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("markets", String.join(",", markets));
        params.put("bookmakers", bookmakers);
        params.put("oddsFormat", "decimal");
        params.put("dateFormat", "iso");
        return params;
    }

    /** One call; a refusal (no key, 4xx, 5xx) is an {@link OddsRefused} with The Odds API's own message. */
    private ResponseEntity<String> call(String path, Map<String, String> params) {
        ResponseEntity<String> res = client.get(path, params);
        if (!res.getStatusCode().is2xxSuccessful()) {
            Map<String, Object> err = JsonMaps.parse(res.getBody() == null || res.getBody().isBlank() ? "{}" : res.getBody());
            String reason = JsonMaps.text(err.get("message"));
            throw new OddsRefused(res.getStatusCode().value(), reason != null ? reason : JsonMaps.text(err.get("detail")));
        }
        return res;
    }

    private static String body(ResponseEntity<String> res) {
        return res.getBody() == null || res.getBody().isBlank() ? "[]" : res.getBody();
    }

    private static Double decimal(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return o == null ? null : Double.parseDouble(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Long longOrNull(String s) {
        Double d = decimal(s);
        return d == null ? null : d.longValue();
    }
}
