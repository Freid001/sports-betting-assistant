package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;

import io.github.freid001.localapp.json.Json;
import io.github.freid001.localapp.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;

/**
 * Saves whole-tournament odds pulls in the odds tables (odds_fetches, odds_events, odds_prices) so the app
 * can read them again without spending credits. Only a refresh calls The Odds API.
 */
@Service
public class OddsCacheService {

    private static final Pattern SAFE_LIST = Pattern.compile("[a-z0-9_,]*");

    /** Markets that come with Refresh Odds (one request per competition). */
    static final List<String> BULK_MARKETS = List.of("h2h", "totals", "spreads");
    /** Used if odds-api.bookmakers isn't set: Sky Bet and the extra markets it has through The Odds API. */
    private static final Map<String, String> DEFAULT_BOOKMAKERS = Map.of("skybet",
            "alternate_totals,btts,h2h_3_way_h1,halftime_fulltime,player_goal_scorer_anytime,player_first_goal_scorer");

    private final OddsApiClient client;
    private final Store store;
    private final OddsRepository odds;   // the saved odds: this fetches, that keeps and reads
    private final List<String> tournaments;
    /** Bookmakers you can pick (odds-api.bookmakers) and the extra markets each offers, in settings order. */
    private final Map<String, List<String>> bookmakerMarkets;
    /** Credits left this month, from The Odds API's last answer (-1 until we've seen one). */
    private volatile long creditsLeft = -1;

    private final io.github.freid001.sportsbettingassistant.repository.GameRepository games;

    private io.github.freid001.sportsbettingassistant.service.SettingsService settings;   // the Bookmaker's Off: no odds fetched

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setSettings(io.github.freid001.sportsbettingassistant.service.SettingsService settings) {
        this.settings = settings;
    }

    /** Odds are off in Settings (the Bookmaker's Off): nothing that spends credits is asked for. */
    private void requireOdds() {
        if (settings != null && !settings.oddsOn()) {
            throw new IllegalStateException("Odds are off in Settings (Bookmaker: Off), so no Odds API credits are spent.");
        }
    }

    @org.springframework.beans.factory.annotation.Autowired
    public OddsCacheService(OddsApiClient client, Store store,
                            io.github.freid001.sportsbettingassistant.config.OddsApiProperties oddsApi,
                            io.github.freid001.sportsbettingassistant.config.FootballProperties football,
                            OddsRepository odds, io.github.freid001.sportsbettingassistant.repository.GameRepository games) {
        this.client = client;
        this.store = store;
        this.odds = odds;
        this.games = games;
        Map<String, String> books = oddsApi.bookmakers() == null || oddsApi.bookmakers().isEmpty()
                ? DEFAULT_BOOKMAKERS : oddsApi.bookmakers();
        Map<String, List<String>> markets = new LinkedHashMap<>();
        books.forEach((book, list) -> markets.put(OddsApiClient.safeId(book), List.of(checkList(list, "extra markets").split(","))));
        this.bookmakerMarkets = java.util.Collections.unmodifiableMap(markets);
        this.tournaments = football.tournaments().stream().map(String::trim).filter(t -> !t.isEmpty())
                .map(t -> FOOTBALL_API_PREFIX + OddsApiClient.safeId(t)).toList();
    }

    /** Tests: odds-api and football from these settings. */
    public OddsCacheService(OddsApiClient client, Store store, Environment env) {
        this(client, store, io.github.freid001.sportsbettingassistant.config.OddsApiProperties.from(env),
                io.github.freid001.sportsbettingassistant.config.FootballProperties.from(env), new OddsRepository(store),
                new io.github.freid001.sportsbettingassistant.repository.GameRepository(store));
    }

    /** The Odds API calls football "soccer"; we only use that word when talking to the API. */
    public static final String FOOTBALL_API_PREFIX = "soccer_";

    /** Our name for an API sport key, e.g. soccer_uefa_champs_league -> uefa_champs_league. */
    public static String footballName(String sportKey) {
        return sportKey.startsWith(FOOTBALL_API_PREFIX) ? sportKey.substring(FOOTBALL_API_PREFIX.length()) : sportKey;
    }

    /**
     * My football tournaments as API sport keys: the configured ones (football.tournaments) less any switched off in
     * Settings' Competitions. Refresh Odds, Refresh Matches and the Football page all go by these.
     */
    public List<String> tournaments() {
        if (settings == null) {
            return tournaments;
        }
        List<String> off = settings.competitionsOff();
        return off.isEmpty() ? tournaments : tournaments.stream().filter(t -> !off.contains(t)).toList();
    }

    /** Every configured tournament (football.tournaments), on or off in Settings. */
    public List<String> allTournaments() {
        return tournaments;
    }

    /**
     * Refreshes every configured tournament that currently has fixtures. The in-season check
     * (/sports) is free, so inactive tournaments cost nothing. Returns a JSON summary.
     */
    public String refreshAll(String markets, String bookmakers, int days) {
        requireOdds();
        ResponseEntity<String> sports = client.get("/sports", Map.of());
        if (!sports.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("Could not load the sports list: " + sports.getBody());
        }
        String active = sports.getBody() == null ? "" : sports.getBody();
        StringBuilder out = new StringBuilder("[");
        for (String sport : tournaments) {
            if (out.length() > 1) {
                out.append(',');
            }
            out.append("{\"sport\":\"").append(sport).append("\",");
            if (!active.contains("\"key\":\"" + sport + "\"")) {
                out.append("\"status\":\"inactive\",\"credits\":0}");
                continue;
            }
            ResponseEntity<String> res = refresh(sport, markets, bookmakers, days);
            String cost = Optional.ofNullable(res.getHeaders().getFirst("x-requests-last")).orElse("0")
                    .replaceAll("[^0-9]", "");
            if (res.getStatusCode().is2xxSuccessful()) {
                int events = eventCount(sport);
                out.append("\"status\":\"refreshed\",\"events\":").append(events)
                        .append(",\"credits\":").append(cost.isEmpty() ? "0" : cost).append('}');
            } else {
                out.append("\"status\":\"error ").append(res.getStatusCode().value())
                        .append("\",\"credits\":0}");
            }
        }
        return out.append(']').toString();
    }

    /**
     * One API call for every event in the sport starting within {@code days}.
     * Cost = number of markets x regions (up to 10 bookmakers count as one region).
     */
    public ResponseEntity<String> refresh(String sport, String markets, String bookmakers, int days) {
        requireOdds();
        OddsApiClient.safeId(sport);
        markets = checkList(markets, "markets");
        bookmakers = checkList(bookmakers, "bookmakers");
        if (days < 1 || days > 60) {
            throw new IllegalArgumentException("days must be between 1 and 60");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Map<String, String> params = new LinkedHashMap<>();
        params.put("markets", markets);
        params.put("bookmakers", bookmakers);
        params.put("oddsFormat", "decimal");
        params.put("dateFormat", "iso");
        params.put("commenceTimeFrom", now.toString());
        params.put("commenceTimeTo", now.plus(days, ChronoUnit.DAYS).toString());

        ResponseEntity<String> res = client.get("/sports/" + sport + "/odds", params);
        remember(res);
        if (!res.getStatusCode().is2xxSuccessful()) {
            return res;
        }
        String cost = Optional.ofNullable(res.getHeaders().getFirst("x-requests-last")).orElse("").replaceAll("[^0-9]", "");
        save(sport, now.toString(), days, markets, bookmakers, cost, res.getBody());
        return ResponseEntity.status(res.getStatusCode()).headers(res.getHeaders()).body(read(sport).orElse("{}"));
    }

    // ---------------------------------------------------------------- the matches coming up (free)

    /** The matches are listed again at most this often (each list is free, but there's no need to keep asking). */
    static final java.time.Duration LIST_EVERY = java.time.Duration.ofMinutes(30);
    private volatile Instant lastListed;

    /** Clear Data (Settings): the matches are listed again next time (the list is free). */
    @org.springframework.context.event.EventListener
    public void onCleared(io.github.freid001.localapp.repository.Store.DataCleared e) {
        lastListed = null;
    }

    /**
     * The matches coming up in each of my tournaments that's in season, within {@code days}: The Odds API's events list,
     * which is free (no credits). Saved like a Refresh Odds' matches but without odds, so the Football page lists
     * every match before any odds are fetched, and Refresh Odds can say what it will cost. A match that's no longer
     * listed and has no odds is removed (one with odds is left for Refresh Odds to tidy). At most every 30 minutes
     * unless {@code force}. Returns [{sport, status, events}].
     */
    public List<Map<String, Object>> listMatches(int days, boolean force) {
        if (days < 1 || days > 60) {
            throw new IllegalArgumentException("days must be between 1 and 60");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<Map<String, Object>> out = new ArrayList<>();
        if (!force && lastListed != null && lastListed.plus(LIST_EVERY).isAfter(now)) {
            return out;
        }
        lastListed = now;
        ResponseEntity<String> sports = client.get("/sports", Map.of());
        if (!sports.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("Could not load the sports list: " + sports.getBody());
        }
        String active = sports.getBody() == null ? "" : sports.getBody();
        for (String sport : tournaments) {
            Map<String, Object> r = new LinkedHashMap<>();
            r.put("sport", sport);
            out.add(r);
            if (!active.contains("\"key\":\"" + sport + "\"")) {
                r.put("status", "inactive");
                continue;
            }
            Map<String, String> params = new LinkedHashMap<>();
            params.put("dateFormat", "iso");
            params.put("commenceTimeFrom", now.toString());
            params.put("commenceTimeTo", now.plus(days, ChronoUnit.DAYS).toString());
            ResponseEntity<String> res = client.get("/sports/" + sport + "/events", params);
            if (!res.getStatusCode().is2xxSuccessful()) {
                r.put("status", "error " + res.getStatusCode().value());
                continue;
            }
            List<Map<String, Object>> events = Json.maps(Json.parse("{\"e\":" + res.getBody() + "}").get("e"));
            saveListed(sport, events);
            r.put("status", "listed");
            r.put("events", events.size());
        }
        games.linkOddsEvents();   // new matches: each to its game (once)
        return out;
    }

    /** Saves a sport's listed matches (no odds); removes the ones no longer listed that have no odds. */
    private void saveListed(String sport, List<Map<String, Object>> events) {
        java.util.Set<String> ids = new java.util.HashSet<>();
        events.forEach(e -> ids.add(Json.text(e.get("id"))));
        store.transaction(() -> {
            for (String old : odds.unpricedEvents(sport)) {
                if (!ids.contains(old)) {
                    odds.deleteEvent(old);
                }
            }
            for (Map<String, Object> e : events) {
                String id = Json.text(e.get("id"));
                if (id == null) {
                    continue;
                }
                odds.saveEvent(id, sport, e);
            }
        });
    }

    /** A free call (/sports) whose response headers carry the credits used and remaining. */
    public ResponseEntity<String> quota() {
        return client.get("/sports", Map.of());
    }

    // ---------------------------------------------------------------- tables: odds_fetches, odds_events, odds_prices

    /**
     * Saves one Refresh Odds of a sport ({@code eventsJson} is The Odds API's array): updates its matches and replaces
     * their match-result prices. Extra markets fetched per match are kept; matches no longer listed (started or
     * finished) are removed with everything saved for them.
     */
    public void save(String sport, String fetchedAt, int days, String markets, String bookmakers, String credits,
                     String eventsJson) {
        List<Map<String, Object>> events = Json.maps(Json.parse("{\"e\":" + eventsJson + "}").get("e"));
        java.util.Set<String> ids = new java.util.HashSet<>();
        events.forEach(e -> ids.add(Json.text(e.get("id"))));
        java.util.Set<String> replaced = new java.util.HashSet<>(BULK_MARKETS);
        // Only this refresh's bookmakers are replaced: another bookmaker's saved prices are kept
        java.util.Set<String> replacedBooks = new java.util.HashSet<>(List.of(checkList(bookmakers, "bookmakers").split(",")));
        if (markets != null) {
            replaced.addAll(List.of(markets.split(",")));
        }
        store.transaction(() -> {
            for (String old : odds.eventIds(sport)) {
                if (!ids.contains(old)) {
                    odds.deleteEvent(old);
                }
            }
            for (Map<String, Object> e : events) {
                String id = Json.text(e.get("id"));
                if (id == null) {
                    continue;
                }
                odds.saveEvent(id, sport, e);
                odds.savePrices(id, Json.maps(e.get("bookmakers")), replaced, replacedBooks);
            }
            odds.saveFetch(sport, fetchedAt, days, credits == null || credits.isBlank() ? null : number(credits));
            odds.saveList("odds_fetch_markets", "market", sport, markets);
            odds.saveList("odds_fetch_bookmakers", "bookmaker", sport, bookmakers);
        });
        games.linkOddsEvents();   // new events: each to its game (once)
    }

    // ---------------------------------------------------------------- all markets, one request per match

    /** The extra markets asked for per match (application.yaml odds-api.extra-markets). */
    public Map<String, List<String>> extraMarkets() {
        return bookmakerMarkets;
    }

    /**
     * The bookmaker picked in Refresh Odds (Sky Bet until another is picked). One choice for the whole app: the pages
     * show its prices and the live odds at each point are fetched from it.
     */
    public String bookmaker() {
        return odds.bookmaker().filter(bookmakerMarkets::containsKey).orElse("skybet");
    }

    /** Picks the bookmaker (one listed in odds-api.bookmakers). */
    public String setBookmaker(String key) {
        if (!bookmakerMarkets.containsKey(key)) {
            throw new IllegalArgumentException("Unknown bookmaker: " + key);
        }
        odds.saveBookmaker(key);
        return key;
    }

    /** The extra markets one bookmaker offers (odds-api.bookmakers); an error for a bookmaker not listed there. */
    public List<String> extraMarkets(String bookmaker) {
        List<String> markets = bookmakerMarkets.get(bookmaker);
        if (markets == null) {
            throw new IllegalArgumentException("Pick one of these bookmakers: " + String.join(", ", bookmakerMarkets.keySet()));
        }
        return markets;
    }

    /**
     * Extra markets: one request per saved match kicking off within {@code days}, asking for every extra market the
     * bookmaker offers. The Odds API charges 1 credit per market it returns for that match. Uses every credit left:
     * stops only when none are left (or The Odds API refuses). Returns {sport, matches, credits, markets, stopped}.
     */
    public Map<String, Object> refreshExtras(String sport, int days, String bookmaker) {
        return refreshExtras(sport, days, bookmaker, extraMarkets(bookmaker));
    }

    /**
     * The same, for just the ticked markets (each must be one of odds-api.extra-markets). Only those markets'
     * saved prices are replaced, so markets fetched earlier and not ticked this time are kept.
     */
    public Map<String, Object> refreshExtras(String sport, int days, String bookmaker, List<String> markets) {
        return refreshExtras(sport, days, bookmaker, markets, null);
    }

    /** The same, for just the matches with these event ids (e.g. ones a favourite team plays in); null means all. */
    public Map<String, Object> refreshExtras(String sport, int days, String bookmaker, List<String> markets,
                                             java.util.Collection<String> onlyIds) {
        requireOdds();
        OddsApiClient.safeId(sport);
        if (onlyIds != null) {
            onlyIds.forEach(OddsApiClient::safeId);
        }
        List<String> offered = extraMarkets(bookmaker);
        if (markets == null || markets.isEmpty() || !offered.containsAll(markets)) {
            throw new IllegalArgumentException("Pick one or more of: " + String.join(", ", offered));
        }
        if (days < 1 || days > 60) {
            throw new IllegalArgumentException("days must be between 1 and 60");
        }
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<String> ids = odds.eventIdsBetween(sport, now.toString(), now.plus(days, ChronoUnit.DAYS).toString());
        if (onlyIds != null) {
            ids = ids.stream().filter(onlyIds::contains).toList();
        }
        if (creditsLeft < 0 && !ids.isEmpty()) {
            remember(quota());   // free call, just to know how many credits are left
        }
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Integer> returned = new java.util.TreeMap<>();
        int matches = 0, credits = 0, errors = 0;
        String stopped = null, lastError = null;
        Map<String, String> params = new LinkedHashMap<>();
        params.put("markets", String.join(",", markets));
        params.put("bookmakers", bookmaker);
        params.put("oddsFormat", "decimal");
        params.put("dateFormat", "iso");
        for (String id : ids) {
            if (creditsLeft == 0) {
                stopped = "Stopped: no credits left this month.";
                break;
            }
            ResponseEntity<String> res = client.get("/sports/" + sport + "/events/" + OddsApiClient.safeId(id) + "/odds", params);
            remember(res);
            if (!res.getStatusCode().is2xxSuccessful()) {
                if (res.getStatusCode().value() == 401 || res.getStatusCode().value() == 429) {
                    stopped = "Stopped: The Odds API answered " + res.getStatusCode().value() + ".";
                    break;
                }
                errors++;   // e.g. the match has started and is no longer listed
                lastError = "HTTP " + res.getStatusCode().value() + ": " + Json.text(Json.parse(res.getBody()).get("message"));
                continue;
            }
            int cost = number(res.getHeaders().getFirst("x-requests-last"));
            java.util.Set<String> got = new java.util.TreeSet<>();
            store.transaction(() -> {
                got.addAll(odds.savePrices(id, Json.maps(Json.parse(res.getBody()).get("bookmakers")), new java.util.HashSet<>(markets),
                        java.util.Set.of(bookmaker)));
                odds.saveExtraFetch(id, bookmaker, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(), cost, got);
            });
            got.forEach(m -> returned.merge(m, 1, Integer::sum));
            matches++;
            credits += cost;
        }
        out.put("sport", sport);
        out.put("bookmaker", bookmaker);
        out.put("matches", matches);
        out.put("credits", credits);
        out.put("markets", returned);
        out.put("errors", errors);
        out.put("lastError", lastError);
        out.put("stopped", stopped);
        return out;
    }

    /** Markets fetched in-play: the match result plus whichever of these the bookmaker offers. */
    static final List<String> LIVE_MARKETS = List.of("alternate_totals", "totals", "btts", "draw_no_bet");
    /** The points in a match that in-play prices are saved for (the match page's timeline). */
    static final List<String> LIVE_POINTS = List.of("30", "HT", "60", "80");

    /**
     * In-play prices for one match right now (The Odds API lists games while they're being played): the match
     * result plus the goals, BTTS and Draw No Bet markets this bookmaker offers. 1 credit per market returned.
     * Saved apart from the pre-match prices, under the point in the match they were fetched at (10, 25, HT, 60, 80),
     * so clicking that point on the timeline later shows them again without another call.
     * Returns {eventId, bookmaker, point, fetchedAt, credits, markets:[{key, outcomes:[{name, price, point}]}]}.
     */
    public Map<String, Object> refreshLive(String sport, String eventId, String bookmaker, String point) {
        return refreshLive(sport, eventId, bookmaker, point, null);
    }

    /**
     * As above, but exactly {@code only} (null: the usual match result + goals + BTTS): e.g. what's ticked in
     * Settings. Markets this bookmaker doesn't offer are left out ("h2h" is always offered).
     */
    public Map<String, Object> refreshLive(String sport, String eventId, String bookmaker, String point, List<String> only) {
        return fetchLive(sport, eventId, bookmaker, point, only, true);
    }

    /**
     * Test: the in-play prices for exactly these markets right now, without saving them under any point (so the bet
     * windows aren't touched). Charged like a bet window: 1 credit per market returned.
     */
    public Map<String, Object> testLive(String sport, String eventId, String bookmaker, List<String> only) {
        return fetchLive(sport, eventId, bookmaker, null, only, false);
    }

    private Map<String, Object> fetchLive(String sport, String eventId, String bookmaker, String point, List<String> only, boolean save) {
        requireOdds();
        OddsApiClient.safeId(sport);
        OddsApiClient.safeId(eventId);
        if (save && !LIVE_POINTS.contains(point)) {
            throw new IllegalArgumentException("Unknown point in the match: " + point);
        }
        List<String> offered = extraMarkets(bookmaker);
        List<String> markets = new ArrayList<>();
        if (only == null || only.isEmpty()) {
            markets.add("h2h");
            for (String m : offered) {
                if (LIVE_MARKETS.contains(m)) {
                    markets.add(m);
                }
            }
        } else {
            for (String m : only) {
                // h2h and totals (the main goal line) are the featured markets: always there, not in "offered"
                if (("h2h".equals(m) || "totals".equals(m) || offered.contains(m)) && !markets.contains(m)) {
                    markets.add(m);
                }
            }
        }
        if (creditsLeft == 0) {
            throw new IllegalStateException("No Odds API credits left this month.");
        }
        Map<String, String> params = new LinkedHashMap<>();
        params.put("markets", String.join(",", markets));
        params.put("bookmakers", bookmaker);
        params.put("oddsFormat", "decimal");
        params.put("dateFormat", "iso");
        ResponseEntity<String> res = client.get("/sports/" + sport + "/events/" + eventId + "/odds", params);
        remember(res);
        if (!res.getStatusCode().is2xxSuccessful()) {
            throw new IllegalStateException("The Odds API answered " + res.getStatusCode().value() + ": "
                    + Json.text(Json.parse(res.getBody()).get("message")));
        }
        List<Map<String, Object>> got = new ArrayList<>();
        for (Map<String, Object> b : Json.maps(Json.parse(res.getBody()).get("bookmakers"))) {
            if (bookmaker.equals(b.get("key"))) {
                for (Map<String, Object> m : Json.maps(b.get("markets"))) {
                    List<Map<String, Object>> outcomes = new ArrayList<>();
                    for (Map<String, Object> o : Json.maps(m.get("outcomes"))) {
                        Map<String, Object> x = new LinkedHashMap<>();
                        x.put("name", o.get("name"));
                        x.put("price", o.get("price"));
                        if (o.get("point") != null) {
                            x.put("point", o.get("point"));
                        }
                        if (o.get("description") != null) {
                            x.put("description", o.get("description"));   // the player, in goalscorer markets ("Yes" is the name)
                        }
                        outcomes.add(x);
                    }
                    got.add(Map.of("key", String.valueOf(m.get("key")), "outcomes", outcomes));
                }
            }
        }
        if (got.isEmpty()) {   // e.g. after full time, or the bookmaker has suspended its markets: keep what was saved
            throw new IllegalStateException("The bookmaker has no in-play odds for this match right now (asked for "
                    + String.join(", ", markets) + "). Nothing was charged and the saved odds are kept.");
        }
        String fetchedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        int cost = number(res.getHeaders().getFirst("x-requests-last"));
        if (save) {
            store.transaction(() -> odds.saveLivePoint(eventId, bookmaker, point, fetchedAt, cost, got));
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eventId", eventId);
        out.put("bookmaker", bookmaker);
        out.put("point", point);
        out.put("fetchedAt", fetchedAt);
        out.put("credits", cost);
        out.put("asked", markets);
        out.put("markets", got);
        return out;
    }

    /** Odds API credits left this month, as of the last call (-1 if unknown). */
    public long creditsLeft() {
        return creditsLeft;
    }

    /**
     * The saved odds event for a GOAL API game (its fixture id), through the game both are linked to.
     * Returns {sport, id}, or empty if it isn't in the saved odds.
     */
    public Optional<Map<String, String>> findEvent(String goalFixtureId) {
        return games.game(io.github.freid001.sportsbettingassistant.repository.GameRepository.GOAL, goalFixtureId)
                .flatMap(games::oddsEvent)
                .flatMap(id -> odds.sportOf(id).map(sport -> Map.of("sport", sport, "id", id)));
    }

    /**
     * The in-play prices saved for a match (no API call), by point in the match:
     * {eventId, bookmaker, points:{"HT":{fetchedAt, credits, markets}, ...}} (points is empty when there are none).
     */
    public Map<String, Object> live(String eventId, String bookmaker) {
        Map<String, Object> points = odds.livePoints(eventId, bookmaker);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("eventId", eventId);
        out.put("bookmaker", bookmaker);
        out.put("points", points);
        return out;
    }

    /**
     * Which markets each bookmaker in a region has for one match (The Odds API's event markets endpoint,
     * 1 credit). A diagnostic: shows e.g. whether Betfred offers BTTS where Sky Bet doesn't.
     * Returns {sport, eventId, home, away, credits, bookmakers:{key:[markets]}}.
     */
    public Map<String, Object> availableMarkets(String sport, String eventId, String regions) {
        OddsApiClient.safeId(sport);
        OddsApiClient.safeId(eventId);
        String region = checkList(regions, "regions");
        ResponseEntity<String> res = client.get("/sports/" + sport + "/events/" + eventId + "/markets", Map.of("regions", region));
        remember(res);
        if (!res.getStatusCode().is2xxSuccessful()) {
            throw new IllegalArgumentException("The Odds API answered " + res.getStatusCode().value() + ": "
                    + Json.text(Json.parse(res.getBody()).get("message")));
        }
        Map<String, Object> body = Json.map(Json.parse(res.getBody()));
        Map<String, Object> books = new java.util.TreeMap<>();
        for (Map<String, Object> b : Json.maps(body.get("bookmakers"))) {
            books.put(Json.text(b.get("key")), Json.maps(b.get("markets")).stream().map(x -> Json.text(x.get("key"))).sorted().toList());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sport", sport);
        out.put("eventId", eventId);
        out.put("home", body.get("home_team"));
        out.put("away", body.get("away_team"));
        out.put("credits", number(res.getHeaders().getFirst("x-requests-last")));
        out.put("bookmakers", books);
        return out;
    }

    private void remember(ResponseEntity<String> res) {
        String left = res.getHeaders().getFirst("x-requests-remaining");
        if (left != null && !left.isBlank()) {
            creditsLeft = (long) Double.parseDouble(left.trim());
        }
    }

    private static int number(String s) {
        try {
            return s == null ? 0 : (int) Double.parseDouble(s.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Saved odds for a sport, in the shape the pages use: {sport, fetchedAt, ..., events:[The Odds API events]}. Free. */
    public Optional<String> read(String sport) {
        OddsApiClient.safeId(sport);
        return odds.header(sport).map(out -> {
            out.put("events", odds.events(sport));
            return Json.write(out);
        }).or(() -> eventCount(sport) == 0 ? Optional.empty() : Optional.of(Json.write(listedOnly(sport))));
    }

    /** A sport whose matches are listed but whose odds haven't been fetched yet (fetchedAt null). */
    private Map<String, Object> listedOnly(String sport) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sport", sport);
        out.put("fetchedAt", null);
        out.put("days", null);
        out.put("creditsUsed", null);
        out.put("markets", "");
        out.put("bookmakers", "");
        out.put("events", odds.events(sport));
        return out;
    }

    // ---------------------------------------------------------------- the match list: GOAL API's games, with odds

    /** A game stays in the list until this long after kick-off (so today's games, live and just played, are there). */
    static final java.time.Duration LIST_AFTER_KICKOFF = java.time.Duration.ofHours(12);

    /**
     * The Football page's matches for one of my tournaments, in the same shape as {@link #read}: GOAL API's games
     * (saved by Refresh Matches: its upcoming fixtures) from 12 hours ago to {@code days} ahead, each with our game id as
     * "id", The Odds API's id as "oddsId" and its saved odds when it's matched to an odds event (else no odds yet).
     * Only GOAL API's games are listed: an odds event no game is matched to isn't (Refresh Matches brings the games).
     * Empty if there are none. Free: nothing is fetched.
     */
    public Optional<String> readGames(String sport, int days) {
        OddsApiClient.safeId(sport);
        games.linkOddsEvents();   // games saved by Refresh Matches since: matched to the odds events now
        String code = io.github.freid001.sportsbettingassistant.model.Competitions.CODES.get(footballName(sport));
        Instant now = Instant.now();
        String from = now.minus(LIST_AFTER_KICKOFF).truncatedTo(ChronoUnit.SECONDS).toString();
        String to = now.plus(days, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString();
        Map<String, Map<String, Object>> priced = new LinkedHashMap<>();   // the saved odds events, by id
        odds.events(sport).forEach(e -> priced.put(String.valueOf(e.get("id")), e));
        List<Map<String, Object>> list = new ArrayList<>();
        if (code != null) {
            for (OddsRepository.Game g : odds.games(code, from, to)) {
                String oddsId = g.oddsId();
                Map<String, Object> e = oddsId == null ? null : priced.remove(oddsId);
                Map<String, Object> ev = new LinkedHashMap<>();
                if (e != null) {
                    ev.putAll(e);   // its odds, and The Odds API's spelling of the names (the prices use them)
                } else {
                    ev.put("sport_key", sport);
                    ev.put("sport_title", io.github.freid001.sportsbettingassistant.model.Competitions.NAMES.get(code));
                    ev.put("commence_time", g.kickoffAt());
                    ev.put("home_team", g.home());
                    ev.put("away_team", g.away());
                    ev.put("extras_fetched_at", new LinkedHashMap<String, String>());
                    ev.put("bookmakers", new ArrayList<Map<String, Object>>());
                }
                ev.put("id", String.valueOf(g.id()));
                ev.put("oddsId", e == null ? null : oddsId);
                ev.put("game_id", g.id());
                ev.put("home_team_id", g.homeTeamId());
                ev.put("away_team_id", g.awayTeamId());
                // a finished game's score from its saved result (Refresh Matches), e.g. "2–1"
                if ("FINISHED".equals(g.status()) && g.homeGoals() != null && g.awayGoals() != null) {
                    ev.put("result", g.homeGoals() + "–" + g.awayGoals());
                }
                list.add(ev);
            }
        }
        if (list.isEmpty()) {
            return Optional.empty();
        }
        list.sort(java.util.Comparator.comparing(ev -> String.valueOf(ev.get("commence_time"))));
        Map<String, Object> out = odds.header(sport).orElseGet(() -> listedOnly(sport));
        out.put("events", list);
        return Optional.of(Json.write(out));
    }

    /** Whether one of my tournaments has GOAL API games to list. */
    public boolean hasGames(String sport) {
        String code = io.github.freid001.sportsbettingassistant.model.Competitions.CODES.get(footballName(sport));
        String from = Instant.now().minus(LIST_AFTER_KICKOFF).truncatedTo(ChronoUnit.SECONDS).toString();
        return code != null && odds.hasGames(code, from);
    }

    /** Whether a sport's saved odds have any matches (Refresh Matches only fetches for those). */
    public boolean hasFixtures(String sport) {
        return eventCount(sport) > 0;
    }

    /** How many matches a sport's saved odds have. */
    public int eventCount(String sport) {
        return odds.eventCount(sport);
    }

    /** Football tournaments (API sport keys) that have saved matches (with odds, or just listed). */
    public List<String> cachedSports() {
        return odds.sportsLike(FOOTBALL_API_PREFIX + "%");
    }

    private static String checkList(String value, String name) {
        String v = value == null ? "" : value.replaceAll("\\s", "");
        if (v.isEmpty() || !SAFE_LIST.matcher(v).matches()) {
            throw new IllegalArgumentException("Invalid " + name + ": " + value);
        }
        return v;
    }
}
