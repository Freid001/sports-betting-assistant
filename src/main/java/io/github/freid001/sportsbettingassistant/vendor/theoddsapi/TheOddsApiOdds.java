package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import io.github.clockworkcastle.steward.StewardEndpoints;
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
    private final OddsEndpoints calls;   // Steward's: every call checked, counted, saved and logged (odds-endpoints-save)
    private final StewardEndpoints endpoints;   // which calls are due (null: tests of the answers only)

    @org.springframework.beans.factory.annotation.Autowired
    public TheOddsApiOdds(OddsApiClient client, OddsEndpoints calls, StewardEndpoints endpoints) {
        this.client = client;
        this.calls = calls;
        this.endpoints = endpoints;
    }

    /** Tests of the answers only: the calls made straight (not through Steward, so nothing is saved). */
    public TheOddsApiOdds(OddsApiClient client) {
        this(client, new OddsCalls(client), null);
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
        ResponseEntity<String> res = checked(calls.sports());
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
        ResponseEntity<String> res = checked(calls.events(sport, from.toString(), to.toString()));
        return new OddsAnswer<>(matches(body(res), sport), quota(res));
    }

    @Override
    public OddsAnswer<List<Match>> upcoming(String sport, int days) {
        ResponseEntity<String> res = checked(calls.upcoming(sport, days));
        return new OddsAnswer<>(matches(body(res), sport), quota(res));
    }

    /** Steward's rule (@Stale after 30m, from its fetch log): kept across restarts. */
    @Override
    public boolean upcomingDue(String sport, int days) {
        return endpoints == null || endpoints.call(OddsEndpoints::upcoming, sport, days).due().due();
    }

    @Override
    public OddsAnswer<List<Match>> matchOdds(String sport, List<String> markets, List<String> bookmakers, int days) {
        ResponseEntity<String> res = checked(calls.odds(sport, String.join(",", markets), String.join(",", bookmakers), days));
        return new OddsAnswer<>(matches(body(res), sport), quota(res));
    }

    @Override
    public OddsAnswer<Match> extraMarkets(String sport, String eventId, List<String> markets, String bookmaker) {
        ResponseEntity<String> res = checked(calls.extraMarkets(sport, eventId, String.join(",", markets), bookmaker));
        return new OddsAnswer<>(match(res.getBody(), sport, eventId), quota(res));
    }

    @Override
    public OddsAnswer<Match> betWindowOdds(String sport, String eventId, List<String> markets, String bookmaker, String point) {
        ResponseEntity<String> res = checked(calls.betWindow(sport, eventId, String.join(",", markets), bookmaker, point));
        return new OddsAnswer<>(match(res.getBody(), sport, eventId), quota(res));
    }

    @Override
    public OddsAnswer<Match> availableMarkets(String sport, String eventId, String regions) {
        ResponseEntity<String> res = checked(calls.markets(sport, eventId, regions));
        return new OddsAnswer<>(match(res.getBody(), sport, eventId), quota(res));
    }

    @Override
    public Quota quota() {
        return quota(checked(calls.sports()));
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

    /** One call; a refusal (no key, 4xx, 5xx) is an {@link OddsRefused} with The Odds API's own message. */
    static ResponseEntity<String> checked(ResponseEntity<String> res) {
        if (!res.getStatusCode().is2xxSuccessful()) {
            Map<String, Object> err = JsonMaps.parse(res.getBody() == null || res.getBody().isBlank() ? "{}" : res.getBody());
            String reason = JsonMaps.text(err.get("message"));
            throw new OddsRefused(res.getStatusCode().value(), reason != null ? reason : JsonMaps.text(err.get("detail")));
        }
        return res;
    }

    static String body(ResponseEntity<String> res) {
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
