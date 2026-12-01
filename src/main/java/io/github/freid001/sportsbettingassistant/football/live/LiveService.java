package io.github.freid001.sportsbettingassistant.football.live;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.core.env.Environment;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import io.github.freid001.sportsbettingassistant.football.Competitions;
import io.github.freid001.sportsbettingassistant.football.Games;
import io.github.freid001.localapp.json.Json;
import io.github.freid001.localapp.store.Store;

/**
 * Live Stats from GOAL API for the games you tick (up to max-games).
 * <p>
 * While a ticked game is being played, every refresh-minutes it fetches: 1 call per competition playing
 * (today's scores and minutes for that competition) + 1 call per live ticked game (its match stats).
 * Nothing is fetched when no ticked game is on. Everything is saved in the live tables (live_games...),
 * so pages read the saved copy and a restart keeps your ticks.
 * <p>
 * xG: GOAL API has no xG, so we estimate it from shot counts: each shot inside the box (not a penalty)
 * 0.12, each shot outside the box 0.035, each penalty 0.76 (typical average values).
 * <p>
 * Snapshots: a game's stats at points in the match ('30', 'HT', '60', '80', 'FT') for the match page's timeline.
 * {@link #replay} loads a past game once (Post-Match: its stats, 1 call, as HT and FT snapshots; optionally its goals,
 * cards and subs, 3, and commentary, 1). Games with snapshots are kept 14 days.
 */
@Service
public class LiveService {

    private static final Logger log = LoggerFactory.getLogger(LiveService.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");
    /** How long the list of upcoming games is reused before the pop-up fetches it again. */
    private static final Duration LIST_TTL = Duration.ofHours(3);
    /** A ticked game is watched from just before kick-off until it finishes (or 3 hours after kick-off at most). */
    private static final Duration BEFORE = Duration.ofMinutes(2), AFTER = Duration.ofHours(3);
    /** Timeline order of snapshots. */
    static final List<String> PERIODS = List.of("30", "HT", "60", "80", "FT");
    /** How long games with snapshots are kept (other games: 1 day after kick-off). */
    private static final Duration KEEP_SNAPSHOTS = Duration.ofDays(14);

    private final GoalApiClient api;
    private final Store store;
    private final Games games;
    private final Map<String, String> leagues;   // our tournament key -> GOAL API league id
    private final int refreshMinutes, maxGames, reserve;

    private final Map<String, Map<String, Object>> fixtures = new LinkedHashMap<>();  // id -> game summary
    private final Set<String> tracked = new LinkedHashSet<>();
    private final Map<String, Map<String, Object>> stats = new LinkedHashMap<>();     // id -> latest stats
    private final Map<String, Map<String, Map<String, Object>>> snapshots = new LinkedHashMap<>();  // id -> period -> snapshot
    /** What happened in each followed game, worked out refresh by refresh (goals, cards, shots on target...). */
    private final Map<String, List<Map<String, Object>>> timeline = new LinkedHashMap<>();
    private final Map<String, Instant> lastOfficial = new java.util.HashMap<>();   // when a game's official feeds were last read
    /**
     * The match minute a game was picked up at, if it was already being played (0: before kick-off). A bet window
     * it had already passed isn't saved: its stats and odds would be from now, not from then.
     */
    private final Map<String, Integer> followedFrom = new java.util.HashMap<>();
    /** How long after a bet window's minute it's still saved (a refresh can come a few minutes late). */
    static final int WINDOW_GRACE = 5;
    private final Map<String, String[]> keepers = new java.util.HashMap<>();       // each game's goalkeepers [home, away]
    /** GOAL API's commentary of each live followed game is read this often (1 call each time), without Settings. */
    static final Duration COMMENTARY_EVERY = Duration.ofMinutes(1);

    /** How often the commentary is read: at the Data Refresh rate, if Live Commentary is on; null: not read. */
    Duration commentaryEvery() {
        if (settings == null) {
            return COMMENTARY_EVERY;
        }
        int m = refreshMinutes();
        return !settings.liveCommentary() || m <= 0 ? null : Duration.ofMinutes(m);
    }
    private final Map<String, Instant> lastCommentary = new java.util.HashMap<>();
    private final Set<String> keepersTried = new LinkedHashSet<>();   // line-ups read once a game (for the keepers)
    /** When each game was first seen at half time: one read of its stats and commentary then, none until the restart. */
    private final Map<String, Instant> halfTimeFrom = new java.util.HashMap<>();
    /** Each game's commentary as last read: every line, for the Commentary card (kept in memory only). */
    private final Map<String, List<Map<String, Object>>> commentary = new java.util.HashMap<>();
    private final Map<String, Instant> commentaryAt = new java.util.HashMap<>();
    /** Every player with a shot in the last refresh (side -> players), to see who scored or hit the target since. */
    private final Map<String, Map<String, List<Map<String, Object>>>> lastPlayers = new LinkedHashMap<>();
    /** Games (games.id) picked to follow before GOAL API lists them. Ticked on match day. */
    private final Set<Long> following = new LinkedHashSet<>();
    /** Competition and day already looked up for followed games (so a game GOAL API doesn't list costs 1 call a day). */
    private final Set<String> lookedUp = new LinkedHashSet<>();
    private Instant lastRefresh, lastList;
    private ApplicationEventPublisher events;   // tells others (the live odds) when a timeline point is saved

    /** A timeline point saved while it's happening (10, 25, HT, 60, 80): the moment to fetch that point's odds. */
    public record PointSaved(String gameId, String point, String kickoff, String home, String away, String score) {
        public PointSaved(String gameId, String point, String kickoff, String home, String away) {
            this(gameId, point, kickoff, home, away, null);
        }
    }

    @Autowired(required = false)
    void setEvents(ApplicationEventPublisher events) {
        this.events = events;
    }

    private io.github.freid001.sportsbettingassistant.settings.SettingsService settings;   // Live Refresh, picked in Settings

    @Autowired(required = false)
    public void setSettings(io.github.freid001.sportsbettingassistant.settings.SettingsService settings) {
        this.settings = settings;
    }

    /** Minutes between refreshes of followed games: Settings' Live Refresh, else goal-api.refresh-minutes. */
    int refreshMinutes() {
        return settings != null ? settings.liveRefreshMinutes() : refreshMinutes;
    }
    private String warning;

    public LiveService(GoalApiClient api, Environment env,
                       Store store,
                       @Value("${goal-api.refresh-minutes:5}") int refreshMinutes,
                       @Value("${goal-api.max-games:20}") int maxGames,
                       @Value("${goal-api.reserve-calls:50}") int reserve) {
        this.api = api;
        this.store = store;
        this.games = new Games(store);
        this.leagues = Binder.get(env).bind("goal-api.leagues", Bindable.mapOf(String.class, String.class))
                .orElse(Map.of());
        this.refreshMinutes = Math.max(1, refreshMinutes);
        this.maxGames = maxGames;
        this.reserve = reserve;
        load();
    }

    // ---------------------------------------------------------------- what the pages read

    /** Everything the pop-up and the list need. No API calls. */
    public synchronized Map<String, Object> state() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configured", api.configured());
        out.put("refreshMinutes", refreshMinutes());
        out.put("maxGames", maxGames);
        out.put("reserveCalls", reserve);
        out.put("usage", api.usage());
        out.put("lastRefresh", Json.text(lastRefresh));
        out.put("listedAt", Json.text(lastList));
        out.put("watching", !active(Instant.now()).isEmpty());
        out.put("warning", warning);
        out.put("tracked", new ArrayList<>(tracked));
        out.put("following", following.stream().map(this::followed).flatMap(Optional::stream).toList());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> f : fixtures.values()) {
            Map<String, Object> copy = new LinkedHashMap<>(f);
            copy.put("saved", snapshots.containsKey(String.valueOf(f.get("id"))));
            copy.put("eventId", eventId(String.valueOf(f.get("id"))));
            copy.put("gameId", games.game(Games.GOAL, String.valueOf(f.get("id"))).orElse(null));   // our game (the pages' id)
            list.add(copy);
        }
        list.sort(Comparator.comparing(f -> String.valueOf(f.get("kickoff"))));
        out.put("fixtures", list);
        return out;
    }

    /** Reads a game's official events again (see refreshOfficial) and saves them; then the game as match() gives it. */
    public synchronized Map<String, Object> refreshEvents(String id) {
        if (!fixtures.containsKey(id)) {
            throw new IllegalArgumentException("No such game: " + id);
        }
        if (refreshOfficial(id)) {
            lastOfficial.put(id, Instant.now());
            save();
        }
        return match(id);
    }

    /** One game's summary and its latest stats (null if none yet). */
    public synchronized Map<String, Object> match(String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fixture", fixtures.get(id));
        out.put("tracked", tracked.contains(id));
        out.put("stats", stats.get(id));
        out.put("snapshots", snapshotList(id));
        out.put("events", timeline.getOrDefault(id, List.of()));
        out.put("lastRefresh", Json.text(lastRefresh));
        out.put("refreshMinutes", refreshMinutes());
        return out;
    }

    // ---------------------------------------------------------------- pop-up actions

    /** Today's games in our competitions: 1 call per competition, reused for 3 hours. */
    public synchronized Map<String, Object> loadFixtures(boolean force) {
        if (force || lastList == null || lastList.plus(LIST_TTL).isBefore(Instant.now())) {
            LocalDate today = LocalDate.now(UK);
            Map<String, String> params = Map.of("from", today.toString(), "to", today.toString());
            List<String> failed = new ArrayList<>();
            for (Map.Entry<String, String> l : leagues.entrySet()) {
                try {
                    for (Map<String, Object> f : GoalData.list(api.getJson("/leagues/" + l.getValue() + "/fixtures", params))) {
                        put(GoalData.summary(f, l.getKey()));
                    }
                } catch (RuntimeException e) {
                    failed.add(l.getKey());
                    log.warn("GOAL API fixtures for {} failed: {}", l.getKey(), e.getMessage());
                }
            }
            prune();
            lastList = Instant.now();
            warning = failed.isEmpty() ? null : "Couldn't load games for: " + String.join(", ", failed);
            save();
        }
        return state();
    }

    /** Saves the ticked games (unknown ids are ignored, at most max-games). Refreshes now if any is on. */
    public Map<String, Object> track(List<String> ids) {
        boolean refreshNow;
        synchronized (this) {
            List<String> before = new ArrayList<>(tracked);
            tracked.clear();
            for (String id : ids) {
                if (fixtures.containsKey(id) && tracked.size() < maxGames) {
                    tracked.add(id);
                    if (!before.contains(id)) {
                        pickedUp(id);
                    }
                }
            }
            refreshNow = !active(Instant.now()).isEmpty();
            if (refreshNow) {
                lastRefresh = null;   // so the next tick refreshes straight away
            }
            save();
        }
        if (refreshNow) {
            Thread.startVirtualThread(this::tick);
        }
        return state();
    }

    /**
     * Follows a game live from the match page (its play button), even days ahead: on match day it's looked up in
     * GOAL API (1 call per competition and day) and ticked, then refreshed and saved at 30', HT, 60', 80' and FT.
     * A game GOAL API already lists is ticked straight away. id: our game id (games.id), or The Odds API's id for it.
     */
    public synchronized Map<String, Object> follow(String id) {
        long game = gameOf(id);
        String known = fixtureOf(game);
        if (known != null) {
            addTracked(known);
        } else if (following.add(game)) {
            resolveFollowing(Instant.now());
        }
        save();
        return state();
    }

    /** Stops following a game (from the match page): unticks it, or forgets it if it isn't listed yet. */
    public synchronized Map<String, Object> unfollow(String id) {
        gameByAny(id).ifPresent(game -> {
            following.remove(game);
            String known = fixtureOf(game);
            if (known != null) {
                tracked.remove(known);
            }
        });
        save();
        return state();
    }

    private void addTracked(String id) {
        if (tracked.size() < maxGames && tracked.add(id)) {
            pickedUp(id);
        }
    }

    /** Notes the minute a game is picked up at (0 if it hasn't kicked off). */
    private void pickedUp(String id) {
        Map<String, Object> f = fixtures.get(id);
        followedFrom.put(id, f == null || !Json.yes(f.get("live")) ? 0 : matchMinute(f));
    }

    /** The match minute: elapsed (45 at the break), 0 if unknown. */
    static int matchMinute(Map<String, Object> f) {
        if ("HT".equalsIgnoreCase(String.valueOf(f.get("minute")))) {
            return 45;
        }
        try {
            return Integer.parseInt(String.valueOf(f.get("elapsed")).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Whether a bet window ("30", "HT", "60", "80") was reached while the game was followed (with some grace). */
    boolean followedBy(String id, String point) {
        int window = "HT".equals(point) ? 45 : Integer.parseInt(point);
        return followedFrom.getOrDefault(id, 0) <= window + WINDOW_GRACE;
    }

    /** A game by our id (digits: games.id) or by The Odds API's id for it. */
    Optional<Long> gameByAny(String id) {
        if (id != null && id.matches("\\d+")) {
            long g = Long.parseLong(id);
            return games.get(g).map(x -> g);
        }
        return games.game(Games.ODDS, id);
    }

    /** The game (games.id) for our id or an odds event, in a competition GOAL API has; else a message saying why not. */
    private long gameOf(String id) {
        long game = gameByAny(id).orElseThrow(() -> new IllegalArgumentException(
                "This game isn't matched to GOAL API's teams yet (Refresh Odds, then try again)."));
        String tournament = tournamentOf(game);
        if (tournament == null || !leagues.containsKey(tournament)) {
            throw new IllegalArgumentException("No GOAL API league for this game's competition.");
        }
        return game;
    }

    /** Our tournament name ("epl") for a game's competition. */
    private String tournamentOf(long game) {
        return games.get(game).map(g -> Competitions.tournament(String.valueOf(g.get("competition")))).orElse(null);
    }

    /** GOAL API's listed game for one of our games, or null if it isn't listed (yet). */
    private String fixtureOf(long game) {
        return games.sourceId(game, Games.GOAL).filter(fixtures::containsKey).orElse(null);
    }

    /** The Odds API's id for a listed game (through the game both are), or null. */
    private String eventId(String fixtureId) {
        return games.game(Games.GOAL, fixtureId).flatMap(games::oddsEvent).orElse(null);
    }

    /** A followed game as the pop-up lists it: {gameId, eventId, tournament, kickoff, home, away}. */
    private Optional<Map<String, Object>> followed(long game) {
        return store.first("SELECT g.competition, g.kickoff_at, COALESCE(h.short_name, h.name), COALESCE(a.short_name, a.name) "
                + "FROM games g JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id WHERE g.id = ?", rs -> {
                    Map<String, Object> w = new LinkedHashMap<>();
                    w.put("gameId", game);
                    w.put("eventId", games.oddsEvent(game).orElse(null));
                    w.put("tournament", Competitions.tournament(rs.getString(1)));
                    w.put("kickoff", rs.getString(2));
                    w.put("home", rs.getString(3));
                    w.put("away", rs.getString(4));
                    return w;
                }, game);
    }

    /**
     * Keeps a GOAL API game's summary and links it to its game (once: by its teams' GOAL API ids, else their names),
     * so the odds and the match page find it by id.
     */
    private void put(Map<String, Object> f) {
        String id = String.valueOf(f.get("id"));
        fixtures.put(id, f);
        link(f);
        if (GoalData.isFinished(f)) {
            saveResult(id, f);   // finished in GOAL API's list: its score is the game's result (followed or not, no call)
        }
    }

    private void link(Map<String, Object> f) {
        String id = String.valueOf(f.get("id")), code = Competitions.CODES.get(String.valueOf(f.get("tournament")));
        try {
            if (code == null || games.game(Games.GOAL, id).isPresent()) {
                return;
            }
            Optional<Long> home = team(code, f, "home"), away = team(code, f, "away");
            if (home.isPresent() && away.isPresent()) {
                games.link(Games.GOAL, id, code, GoalData.text(f, "kickoff"), home.get(), away.get());
            }
        } catch (RuntimeException e) {
            log.warn("Couldn't link GOAL API game {} to a game: {}", id, e.getMessage());
        }
    }

    private Optional<Long> team(String code, Map<String, Object> f, String side) {
        String goalId = GoalData.text(f, side + "TeamGoalId");
        Optional<Long> byId = goalId == null ? Optional.empty()
                : store.first("SELECT team_id FROM goal_teams WHERE goal_id = ?", rs -> rs.getLong(1), goalId);
        return byId.isPresent() ? byId : games.team(Games.GOAL, code, GoalData.text(f, side));
    }

    /** That day's games in a competition (1 call), kept and linked. */
    private void loadDay(String tournament, String league, String date) {
        for (Map<String, Object> g : GoalData.list(api.getJson("/fixtures/date/" + date, Map.of("leagueId", league)))) {
            put(GoalData.summary(g, tournament));
        }
    }

    /**
     * Ticks followed games that are on today (UK): their competition's games for the day are looked up once
     * (1 call each). Followed games more than a day past kick-off are dropped.
     */
    void resolveFollowing(Instant now) {
        following.removeIf(game -> {
            Instant ko = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
            return ko == null || ko.isBefore(now.minus(Duration.ofDays(1)));
        });
        LocalDate today = LocalDate.ofInstant(now, UK);
        for (Long game : new ArrayList<>(following)) {
            Map<String, Object> g = games.get(game).orElse(null);
            String tournament = tournamentOf(game);
            if (g == null || tournament == null) {
                continue;
            }
            String date = LocalDate.ofInstant(GoalData.instant(g.get("kickoffAt")), UK).toString();
            if (!date.equals(today.toString())) {
                continue;
            }
            String league = leagues.get(tournament);
            if (league != null && lookedUp.add(league + "|" + date)) {
                try {
                    loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    lookedUp.remove(league + "|" + date);   // try again at the next refresh
                    log.warn("GOAL API games for followed {} failed: {}", tournament, e.getMessage());
                    continue;
                }
            }
            String id = fixtureOf(game);
            if (id != null) {
                addTracked(id);
                following.remove(game);
            }
        }
    }

    /**
     * Loads one game once, even a finished one: that day's games in its competition (1 call) to find it and get the
     * scores, then its stats (1 call), saved as HT and FT snapshots and kept 14 days. The game is ticked.
     * eventId: The Odds API's id for the game.
     */
    public synchronized Map<String, Object> replay(String eventId) {
        return replay(eventId, true, true);
    }

    /**
     * Post-Match: a finished game's stats (1 call: HT and FT come together), and if asked its goals, cards and subs
     * (3 calls: who scored, who was booked) and its commentary (1). A game Refresh Matches saved as finished needs no
     * look-up (its GOAL API id and scores are saved); otherwise its day's games are read first (1 call).
     */
    public synchronized Map<String, Object> replay(String eventId, boolean events, boolean withCommentary) {
        long game = gameOf(eventId);
        String tournament = tournamentOf(game);
        Map<String, Object> g = games.get(game).orElseThrow();
        String date = LocalDate.ofInstant(GoalData.instant(g.get("kickoffAt")), UK).toString();
        String known = games.sourceId(game, Games.GOAL).orElse(null);
        if (known != null && !fixtures.containsKey(known) && "FINISHED".equals(g.get("status")) && g.get("homeGoals") != null) {
            put(savedFixture(known, game, g, tournament, date));   // no look-up: the game as Refresh Matches saved it
        }
        String id = fixtureOf(game);
        if (id == null) {
            loadDay(tournament, leagues.get(tournament), date);
            id = fixtureOf(game);
        }
        if (id == null) {
            throw new IllegalArgumentException("Couldn't find this game on " + date + " in GOAL API.");
        }
        loadStats(id, fixtures.get(id));
        tracked.add(id);
        withCommentary = withCommentary && (settings == null || settings.liveCommentary());   // Live Commentary off: not read
        if (events || withCommentary) {
            if (refreshOfficial(id, events ? new LinkedHashSet<>(PARTS) : new LinkedHashSet<>(), withCommentary)) {
                lastOfficial.put(id, Instant.now());
            }
        }
        save();
        return match(id);
    }

    /** A finished game as GOAL API's day list would give it, from what Refresh Matches saved (no call). */
    private Map<String, Object> savedFixture(String id, long game, Map<String, Object> g, String tournament, String date) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", id);
        f.put("tournament", tournament);
        f.put("leagueId", leagues.get(tournament));
        f.put("date", date);
        f.put("kickoff", g.get("kickoffAt"));
        f.put("home", teamName((Long) g.get("homeTeamId")));
        f.put("away", teamName((Long) g.get("awayTeamId")));
        f.put("homeScore", text((Long) g.get("homeGoals")));
        f.put("awayScore", text((Long) g.get("awayGoals")));
        f.put("status", "FINISHED");
        f.put("live", false);
        f.put("minute", "FT");
        f.put("period", "FULL_TIME");
        f.put("htHome", text((Long) g.get("htHome")));
        f.put("htAway", text((Long) g.get("htAway")));
        f.put("updatedAt", Instant.now().toString());
        return f;
    }

    /** A team's short name (GOAL API's naming, as the live cards show it), else its name. */
    private String teamName(Long teamId) {
        return teamId == null ? null : store.first("SELECT COALESCE(short_name, name) FROM teams WHERE id = ?",
                rs -> rs.getString(1), teamId).orElse(null);
    }

    /** One game's stats (1 call), saved as its latest stats plus HT and FT points where it's got that far. */
    private void loadStats(String id, Map<String, Object> f) {
        Map<String, Object> body = api.getJson("/fixtures/" + id + "/statistics", Map.of());
        Map<String, Object> s = GoalData.computeStats(body);
        s.put("minute", f.get("minute"));
        s.put("final", GoalData.isFinished(f));
        stats.put(id, s);
        Map<String, Object> match = Json.map(Json.map(body.get("data")).get("match"));
        List<Map<String, Object>> firstHalf = Json.maps(match.get("firstHalf"));
        boolean pastHalfTime = GoalData.isFinished(f)
                || String.valueOf(f.get("period")).toUpperCase().matches(".*(HALF_TIME|SECOND|2ND).*");
        if (!firstHalf.isEmpty() && pastHalfTime && f.get("htHome") != null) {
            putSnapshot(id, "HT", f.get("htHome"), f.get("htAway"), GoalData.statsFromRows(firstHalf));
        }
        if (GoalData.isFinished(f)) {
            putSnapshot(id, "FT", f.get("homeScore"), f.get("awayScore"), GoalData.statsFromRows(Json.maps(match.get("fullTime"))));
            saveResult(id, f);
        }
    }

    /**
     * A finished game's score in games, the one place scores are kept (the Football list, the match page, form and the
     * prediction log all read it), as soon as GOAL API's list says it's finished: before Refresh Matches brings it.
     */
    private void saveResult(String id, Map<String, Object> f) {
        Long h = whole(f.get("homeScore")), a = whole(f.get("awayScore"));
        if (h == null || a == null) {
            return;
        }
        games.game(Games.GOAL, id).ifPresent(game -> store.update("UPDATE games SET status = 'FINISHED', home_goals = ?, "
                + "away_goals = ?, ht_home = COALESCE(?, ht_home), ht_away = COALESCE(?, ht_away) WHERE id = ?",
                h, a, whole(f.get("htHome")), whole(f.get("htAway")), game));
    }

    private static String text(Long n) {
        return n == null ? null : String.valueOf(n);
    }

    private static Long whole(Object o) {
        try {
            return o == null ? null : Long.valueOf(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * Post-Match for many games at once (Live Stats pop-up): for each competition and day, its games (1 call), then
     * each finished game's stats (1 call) saved as HT and FT points. Games that already have FT are skipped. No odds
     * (finished games have none). list: [{eventId, home, away}] (the names only for the message).
     * Returns {loaded, skipped, missing:[names], calls}.
     */
    public synchronized Map<String, Object> postMatch(List<Map<String, Object>> list) {
        int loaded = 0, skipped = 0, calls = 0;
        List<String> missing = new ArrayList<>();
        Set<String> days = new LinkedHashSet<>();
        for (Map<String, Object> g : list) {
            String name = Json.text(g.get("home")) + " v " + Json.text(g.get("away"));
            Optional<Long> game = gameByAny(Json.text(g.get("gameId") != null ? g.get("gameId") : g.get("eventId")));
            String tournament = game.map(this::tournamentOf).orElse(null);
            String league = tournament == null ? null : leagues.get(tournament);
            Instant ko = game.flatMap(games::get).map(x -> GoalData.instant(x.get("kickoffAt"))).orElse(null);
            if (league == null || ko == null) {
                missing.add(name);
                continue;
            }
            String date = LocalDate.ofInstant(ko, UK).toString();
            if (fixtureOf(game.get()) == null && days.add(league + "|" + date)) {
                try {
                    calls++;
                    loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    log.warn("GOAL API games for {} on {} failed: {}", tournament, date, e.getMessage());
                }
            }
            String id = fixtureOf(game.get());
            if (id == null || !GoalData.isFinished(fixtures.get(id))) {
                missing.add(name);
                continue;
            }
            if (snapshots.getOrDefault(id, Map.of()).containsKey("FT")) {
                skipped++;
                continue;
            }
            try {
                calls++;
                loadStats(id, fixtures.get(id));
                loaded++;
            } catch (RuntimeException e) {
                log.warn("GOAL API stats for {} failed: {}", name, e.getMessage());
                missing.add(name);
            }
        }
        save();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("loaded", loaded);
        out.put("skipped", skipped);
        out.put("missing", missing);
        out.put("calls", calls);
        return out;
    }

    private void putSnapshot(String id, String period, Object homeScore, Object awayScore, Map<String, Object> st) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("period", period);
        snap.put("homeScore", homeScore);
        snap.put("awayScore", awayScore);
        snap.put("xg", st.get("xg"));
        snap.put("rows", st.get("rows"));
        snap.put("savedAt", Instant.now().toString());
        snapshots.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(period, snap);
    }

    /** A game's snapshots in timeline order. */
    private List<Map<String, Object>> snapshotList(String id) {
        Map<String, Map<String, Object>> byPeriod = snapshots.getOrDefault(id, Map.of());
        List<Map<String, Object>> out = new ArrayList<>();
        for (String p : PERIODS) {
            if (byPeriod.containsKey(p)) {
                out.add(byPeriod.get(p));
            }
        }
        return out;
    }

    // ---------------------------------------------------------------- the refresh

    @Scheduled(initialDelay = 15_000, fixedDelay = 10_000)   // checks often (free); calls GOAL API only when a refresh is due
    public synchronized void tick() {
        Instant now = Instant.now();
        if (!following.isEmpty()) {
            int before = following.size();
            resolveFollowing(now);
            if (following.size() != before) {
                save();
            }
        }
        List<Map<String, Object>> on = active(now);
        if (on.isEmpty()) {
            return;
        }
        if (refreshMinutes() <= 0) {   // Data Refresh: Off
            return;
        }
        commentaryDue(on, now);
        if (lastRefresh != null && lastRefresh.plus(Duration.ofMinutes(refreshMinutes())).isAfter(now)) {
            return;
        }
        long left = api.remaining();
        int needed = (int) on.stream().map(f -> f.get("leagueId")).distinct().count() + on.size();
        if (left >= 0 && left - needed < reserve) {
            warning = "Paused: only " + left + " GOAL API calls left today (keeping " + reserve + " spare).";
            lastRefresh = now;
            save();
            return;
        }
        warning = null;
        // 1) Scores, minutes and status: one call per competition and day.
        Map<String, Map<String, Object>> before = new LinkedHashMap<>();   // each game as it was, for the timeline
        for (Map<String, Object> f : on) {
            before.put(String.valueOf(f.get("id")), fixtures.get(String.valueOf(f.get("id"))));
        }
        Set<String> done = new LinkedHashSet<>();
        for (Map<String, Object> f : on) {
            String league = String.valueOf(f.get("leagueId")), date = String.valueOf(f.get("date"));
            if (done.add(league + "|" + date)) {
                try {
                    String tournament = String.valueOf(f.get("tournament"));
                    loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    warning = "Last refresh had errors: " + e.getMessage();
                    log.warn("GOAL API scores failed: {}", e.getMessage());
                }
            }
        }
        // 2) Match stats for each ticked game that is live, plus once more when it has just finished.
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = fixtures.getOrDefault(id, f0);
            boolean live = Json.yes(f.get("live"));
            boolean finishedNeedsFinal = GoalData.isFinished(f) && !(stats.get(id) != null && Json.yes(stats.get(id).get("final")));
            if (!live && !finishedNeedsFinal) {
                continue;
            }
            Map<String, Object> had = stats.get(id);
            if (quietHalfTime(id, f, had == null ? null : Store.instant(Json.text(had.get("updatedAt"))), now)) {
                continue;   // half time: the HT window's stats are in; the scores call above sees the restart
            }
            try {
                Map<String, Object> body = api.getJson("/fixtures/" + id + "/statistics", Map.of());
                Map<String, Object> s = GoalData.computeStats(body);
                s.put("minute", f.get("minute"));
                s.put("final", GoalData.isFinished(f));
                // GOAL API sometimes answers a live game with no stats at all for a refresh or two: keep the last
                // good ones (so the page doesn't go blank, and the next shots on target are counted from them)
                Map<String, Object> prev = stats.get(id);
                if (GoalData.rowCount(s) == 0 && GoalData.rowCount(prev) > 0) {
                    s.put("rows", prev.get("rows"));
                    s.put("xg", prev.get("xg"));
                    s.put("stale", true);
                    log.info("GOAL API sent no stats for {} at {}': kept the last ones.", id, f.get("minute"));
                }
                @SuppressWarnings("unchecked")
                Map<String, List<Map<String, Object>>> all = (Map<String, List<Map<String, Object>>>) s.remove("allPlayers");
                addEvents(id, before.get(id), f, stats.get(id), s, all);
                stats.put(id, s);
                saveTimelinePoints(id, f, body, s);
            } catch (RuntimeException e) {
                warning = "Last refresh had errors: " + e.getMessage();
                log.warn("GOAL API stats for {} failed: {}", id, e.getMessage());
            }
        }
        lastRefresh = now;
        save();
    }

    /**
     * Saves the timeline points a game has reached, once each: 30', 60' and 80' from the stats so far,
     * HT from the first-half stats once it's past half-time, FT from the full-time stats when it's finished.
     */
    void saveTimelinePoints(String id, Map<String, Object> f, Map<String, Object> body, Map<String, Object> s) {
        Map<String, Map<String, Object>> have = snapshots.getOrDefault(id, Map.of());
        Map<String, Object> match = Json.map(Json.map(body.get("data")).get("match"));
        boolean finished = GoalData.isFinished(f);
        boolean pastHalfTime = finished || String.valueOf(f.get("period")).toUpperCase().matches(".*(HALF_TIME|SECOND|2ND).*");
        List<Map<String, Object>> firstHalf = Json.maps(match.get("firstHalf"));
        boolean atTheBreak = !finished && String.valueOf(f.get("period")).toUpperCase().contains("HALF_TIME")
                || "HT".equalsIgnoreCase(String.valueOf(f.get("minute")));
        // At the break the match stats so far ARE the first half's, and GOAL API's separate first-half block can be
        // much thinner (no shots, no xG): so at the break the full stats; saved later in the 2nd half, the first-half
        // block (the full stats include the 2nd half by then). At the break a thin HT is replaced by a fuller one.
        Map<String, Object> htStats = atTheBreak ? s : firstHalf.isEmpty() ? null : GoalData.statsFromRows(firstHalf);
        boolean fuller = atTheBreak && have.containsKey("HT") && htStats != null
                && GoalData.rowCount(htStats) > GoalData.rowCount(have.get("HT"));
        if (pastHalfTime && htStats != null && f.get("htHome") != null && (!have.containsKey("HT") || fuller) && followedBy(id, "HT")) {
            boolean first = !have.containsKey("HT");
            putSnapshot(id, "HT", f.get("htHome"), f.get("htAway"), htStats);
            if (atTheBreak && first) {
                announce(id, "HT", f);   // the half-time odds only if it's half-time now (not saved late in the 2nd half)
            }
        }
        if (finished && !have.containsKey("FT")) {
            putSnapshot(id, "FT", f.get("homeScore"), f.get("awayScore"), GoalData.statsFromRows(Json.maps(match.get("fullTime"))));
            saveResult(id, f);
        }
        String point = MatchTimeline.pointFor(f);
        if (point != null && !snapshots.getOrDefault(id, Map.of()).containsKey(point) && followedBy(id, point)) {
            putSnapshot(id, point, f.get("homeScore"), f.get("awayScore"), s);
            announce(id, point, f);
        }
    }

    private void announce(String id, String point, Map<String, Object> f) {
        if (events != null) {
            events.publishEvent(new PointSaved(id, point, Json.text(f.get("kickoff")), Json.text(f.get("home")), Json.text(f.get("away")),
                    Json.text(f.get("homeScore")) + "-" + Json.text(f.get("awayScore"))));
        }
    }

    /** Ticked games that are about to start or being played (and not finished with final stats). */
    private List<Map<String, Object>> active(Instant now) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String id : tracked) {
            Map<String, Object> f = fixtures.get(id);
            if (f == null) {
                continue;
            }
            Instant ko = GoalData.instant(f.get("kickoff"));
            if (ko == null || now.isBefore(ko.minus(BEFORE)) || now.isAfter(ko.plus(AFTER))) {
                continue;
            }
            if (GoalData.isOff(f)) {
                continue;
            }
            Map<String, Object> s = stats.get(id);
            if (GoalData.isFinished(f) && s != null && Json.yes(s.get("final"))) {
                continue;
            }
            out.add(f);
        }
        return out;
    }

    // ---------------------------------------------------------------- timeline (goals, cards, shots on target...)

    /**
     * Adds what happened since the last refresh to the game's timeline: kick-off, goals (with the scorer when a
     * player's goal count went up), yellow and red cards and penalties (the team's counts going up), shots on target
     * (a player's count going up, not counting goals), half time, second half and full time. GOAL API gives no event
     * times, so each event gets the minute of the refresh that saw it (within a minute at a 1-minute refresh).
     */
    void addEvents(String id, Map<String, Object> before, Map<String, Object> f, Map<String, Object> prevStats,
                   Map<String, Object> s, Map<String, List<Map<String, Object>>> players) {
        List<Map<String, Object>> list = timeline.computeIfAbsent(id, k -> new ArrayList<>());
        Map<String, List<Map<String, Object>>> prevPlayers = lastPlayers.get(id);
        if (prevPlayers == null && prevStats != null) {   // after a restart: the saved top shooters
            prevPlayers = new LinkedHashMap<>();
            prevPlayers.put("home", Json.maps(prevStats.get("homePlayers")));
            prevPlayers.put("away", Json.maps(prevStats.get("awayPlayers")));
        }
        if (players != null) {
            lastPlayers.put(id, players);
        }
        List<Map<String, Object>> found = MatchTimeline.events(before, f, prevStats, s, prevPlayers, players, list);
        found.forEach(e -> e.put("source", "seen"));
        String[] gk = keepers.get(id);   // a save: that side's keeper (from the line-ups)
        if (gk != null) {
            found.stream().filter(e -> "save".equals(e.get("kind")) && e.get("player") == null)
                    .forEach(e -> e.put("player", "home".equals(e.get("side")) ? gk[0] : gk[1]));
        }
        list.addAll(found);
        boolean big = found.stream().anyMatch(e -> List.of("goal", "yellow", "red", "penalty", "ft").contains(e.get("kind")));
        // GOAL API's own goals, cards and substitutions (who scored, who was booked, who came on): only the feed
        // that's behind the score and the stats, 1 call each; all three once at full time
        boolean ft = found.stream().anyMatch(e -> "ft".equals(e.get("kind")));
        boolean ht = found.stream().anyMatch(e -> "ht".equals(e.get("kind")));
        Set<String> parts = ft ? new LinkedHashSet<>(PARTS) : behind(id, f, s);
        if (ht && s != null && s.get("subs") == null) {
            parts.add("subs");   // no substitution count in the stats: read them at half time (and full time)
        }
        if (!parts.isEmpty()) {
            refreshOfficial(id, parts, false);
            lastOfficial.put(id, Instant.now());
        }
    }

    /** GOAL API's own feeds of match events: goals (/events), cards (/cards), substitutions (/substitutions). */
    static final List<String> PARTS = List.of("goals", "cards", "subs");
    /** How many times a feed is read for the same count (the first read, then 2 retries while a name is missing). */
    static final int TRIES = 3;
    /**
     * How long after the previous read each retry waits: the 2nd at the next refresh, the 3rd and last 5 minutes after
     * that, so GOAL API has a few minutes to name a goal, card or sub. (Full time reads all three again anyway.)
     */
    static final Duration[] RETRY_AFTER = {Duration.ZERO, Duration.ZERO, Duration.ofMinutes(5)};
    /** Reads made per game, feed and count it was behind ("g1|goals|3" -> 2), so a missing name is retried twice. */
    private final Map<String, Integer> tries = new java.util.HashMap<>();
    /** When each of those was last read. */
    private final Map<String, Instant> triedAt = new java.util.HashMap<>();
    /** The time now (tests move it on). */
    java.util.function.Supplier<Instant> clock = Instant::now;

    /**
     * The feeds behind what the score and the stats say: fewer named goals than the score, fewer named cards than the
     * yellow and red cards, fewer named substitutions than the substitutions made. Each is read once when it falls
     * behind, again at the next refresh while it still is, and a last time 5 minutes later: at most 3 times for the
     * same count.
     */
    Set<String> behind(String id, Map<String, Object> f, Map<String, Object> s) {
        List<Map<String, Object>> list = timeline.getOrDefault(id, List.of());
        java.util.function.Predicate<Map<String, Object>> named = e -> "api".equals(e.get("source")) && e.get("player") != null;
        int goals = GoalData.num(Json.text(f.get("homeScore"))) + GoalData.num(Json.text(f.get("awayScore")));
        int cards = statTotal(s, "Yellow cards") + statTotal(s, "Red cards");
        int subs = s == null || !(s.get("subs") instanceof List<?> l) ? 0 : l.stream().mapToInt(v -> GoalData.num(String.valueOf(v))).sum();
        Map<String, int[]> want = new LinkedHashMap<>();
        List<String> goal = List.of("goal"), card = List.of("yellow", "red"), sub = List.of("sub");
        int namedGoals = (int) list.stream().filter(named).filter(e -> goal.contains(e.get("kind"))).count();
        int namedCards = (int) list.stream().filter(named).filter(e -> card.contains(e.get("kind"))).count();
        int namedSubs = (int) list.stream().filter(named).filter(e -> sub.contains(e.get("kind"))).count();
        // also behind when the commentary has one no named event matches (same side, within 2 minutes): the stats'
        // counts can't be trusted on their own (GOAL API's cards feed names managers' cards too, which the stats
        // don't count, so a new player's card could hide behind one)
        want.put("goals", new int[] {Math.max(goals, namedGoals + unmatched(id, goal, list, named)), namedGoals});
        want.put("cards", new int[] {Math.max(cards, namedCards + unmatched(id, card, list, named)), namedCards});
        want.put("subs", new int[] {Math.max(subs, namedSubs + unmatched(id, sub, list, named)), namedSubs});
        Set<String> out = new LinkedHashSet<>();
        want.forEach((part, v) -> {
            if (v[0] > v[1]) {
                String k = id + "|" + part + "|" + v[0];
                int n = tries.getOrDefault(k, 0);
                Instant now = clock.get(), last = triedAt.get(k);
                if (n < TRIES && (last == null || !now.isBefore(last.plus(RETRY_AFTER[n])))) {
                    tries.put(k, n + 1);
                    triedAt.put(k, now);
                    out.add(part);
                }
            }
        });
        return out;
    }

    /**
     * The commentary's goals, cards or subs (by kind) that no named event of that kind matches: same side, same half,
     * within 2 minutes.
     */
    private int unmatched(String id, List<String> kinds, List<Map<String, Object>> list,
                          java.util.function.Predicate<Map<String, Object>> named) {
        int n = 0;
        for (Map<String, Object> l : commentary.getOrDefault(id, List.of())) {
            if (!kinds.contains(l.get("kind")) || l.get("side") == null || !(l.get("sec") instanceof Number num)) {
                continue;
            }
            int sec = num.intValue(), half = sec / 100_000, minute = (sec % 100_000) / 60 + 1;
            boolean found = list.stream().filter(named).filter(e -> kinds.contains(e.get("kind")) && l.get("side").equals(e.get("side")))
                    .anyMatch(e -> {
                        int o = GoalData.num(String.valueOf(e.get("order")));
                        return o / 100_000 == half && Math.abs((o % 100_000) / 100 + (o % 100) / 2 - minute) <= 2;
                    });
            if (!found) {
                n++;
            }
        }
        return n;
    }

    /** Tests: the commentary as if just read (lines in MatchTimeline.commentaryLines' shape). */
    void useCommentary(String id, List<Map<String, Object>> lines) {
        commentary.put(id, lines);
    }

    private static int statTotal(Map<String, Object> s, String label) {
        if (s == null) {
            return 0;
        }
        for (Map<String, Object> r : Json.maps(s.get("rows"))) {
            if (label.equals(r.get("label"))) {
                return GoalData.num(Json.text(r.get("home"))) + GoalData.num(Json.text(r.get("away")));
            }
        }
        return 0;
    }

    // ---------------------------------------------------------------- highlights video


    /** Line-ups come out about an hour before kick-off: they can be fetched from 90 minutes before. */
    static final Duration LINEUPS_FROM = Duration.ofMinutes(90);

    /**
     * One of our games' line-ups as saved (no API call): {announced, players: [{side, role (start | sub | missing),
     * name, number, position}]}; not in yet: {announced: false, from (when they can be fetched), checkedAt (when last
     * looked for, if ever), calls (what fetching them costs: 1, or 2 when the game's GOAL API id isn't known yet)}.
     * They come in when the game is followed (▶: the keepers' call saves them) or with fetchLineups.
     */
    public synchronized Map<String, Object> lineups(long game) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> saved = savedLineups(game);
        out.put("announced", !saved.isEmpty());
        if (!saved.isEmpty()) {
            out.put("players", saved);
            return out;
        }
        games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).ifPresent(k -> out.put("from", k.minus(LINEUPS_FROM).toString()));
        store.first("SELECT checked_at FROM game_lineup_reads WHERE game_id = ?", rs -> rs.getString(1), game)
                .ifPresent(c -> out.put("checkedAt", c));
        out.put("calls", games.sourceId(game, Games.GOAL).isPresent() ? 1 : 2);
        return out;
    }

    /**
     * Fetches a game's line-ups now, as asked on the match page (1 GOAL API call, or 2 when its GOAL API id isn't known
     * yet: its day's games first). Saved once in, and never asked for again. Refused more than 90 minutes before kick-off
     * (they're never out by then). Returns what lineups(game) does.
     */
    public synchronized Map<String, Object> fetchLineups(long game) {
        if (!savedLineups(game).isEmpty()) {
            return lineups(game);
        }
        Instant kickoff = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
        if (kickoff == null) {
            throw new IllegalArgumentException("No such game.");
        }
        if (Instant.now().isBefore(kickoff.minus(LINEUPS_FROM))) {
            throw new IllegalStateException("Line-ups aren't out this early: they come about an hour before kick-off.");
        }
        String id = games.sourceId(game, Games.GOAL).orElse(null);
        if (id == null) {
            String tournament = tournamentOf(game);
            if (tournament == null || !leagues.containsKey(tournament)) {
                throw new IllegalArgumentException("No GOAL API league for this game's competition.");
            }
            loadDay(tournament, leagues.get(tournament), LocalDate.ofInstant(kickoff, UK).toString());
            id = fixtureOf(game);
            if (id == null) {
                throw new IllegalArgumentException("Couldn't find this game in GOAL API.");
            }
        }
        saveLineups(game, MatchTimeline.lineupsOf(api.getJson("/fixtures/" + id + "/lineups", Map.of())));
        return lineups(game);
    }

    /** Keeps a game's line-ups (none: not out yet, so only when it was looked). */
    private void saveLineups(long game, List<Map<String, Object>> players) {
        store.transaction(() -> {
            store.update("INSERT OR REPLACE INTO game_lineup_reads (game_id, checked_at) VALUES (?, ?)", game, Instant.now().toString());
            if (players.isEmpty()) {
                return;
            }
            store.update("DELETE FROM game_lineups WHERE game_id = ?", game);
            for (int i = 0; i < players.size(); i++) {
                Map<String, Object> p = players.get(i);
                store.update("INSERT INTO game_lineups (game_id, seq, side, role, name, number, position) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        game, i, p.get("side"), p.get("role"), p.get("name"), p.get("number"), p.get("position"));
            }
        });
    }

    /**
     * Each side's starting goalkeeper [home, away] for a followed game: from its saved line-ups (no call), else GOAL
     * API's (1 call), whose whole line-ups are kept for the Players card.
     */
    private String[] keepersFor(String fixtureId) {
        Long game = games.game(Games.GOAL, fixtureId).orElse(null);
        List<Map<String, Object>> saved = game == null ? List.of() : savedLineups(game);
        if (saved.isEmpty()) {
            Map<String, Object> body = api.getJson("/fixtures/" + fixtureId + "/lineups", Map.of());
            if (game != null) {
                saveLineups(game, MatchTimeline.lineupsOf(body));
            }
            return MatchTimeline.keepersOf(body);
        }
        String[] gk = new String[2];
        for (Map<String, Object> p : saved) {
            int side = "home".equals(p.get("side")) ? 0 : 1;
            if (gk[side] == null && "start".equals(p.get("role"))
                    && String.valueOf(p.get("position")).toLowerCase(java.util.Locale.ROOT).startsWith("goalkeeper")) {
                gk[side] = Json.text(p.get("name"));
            }
        }
        return gk;
    }

    /** A game's saved line-ups, in GOAL API's order (home's first). */
    private List<Map<String, Object>> savedLineups(long game) {
        return store.query("SELECT side, role, name, number, position FROM game_lineups WHERE game_id = ? ORDER BY seq", rs -> {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("side", rs.getString(1));
            p.put("role", rs.getString(2));
            p.put("name", rs.getString(3));
            p.put("number", rs.getString(4));
            p.put("position", rs.getString(5));
            return p;
        }, game);
    }

    /**
     * A finished game's highlights video as saved: {url, title}, or {} if there's none (no API call). GOAL API
     * (/videos/match/{id}, 1 call) is only asked when the match page's button asks (highlights(id, true)); one found is
     * kept. Videos can turn up days later, so it can be asked again.
     */
    public Map<String, Object> highlights(String id) {
        return highlights(id, false);
    }

    /**
     * fetch: false: as saved only (no call); {checkedAt} when looked for before and none came. true: asks GOAL API
     * now (1 call, as asked on the match page), a finished game only.
     */
    public Map<String, Object> highlights(String id, boolean fetch) {
        Map<String, Object> f;
        synchronized (this) {
            f = fixtures.get(id);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        Long game = games.game(Games.GOAL, id).orElse(null);
        Optional<String[]> saved = game == null ? Optional.empty()
                : store.first("SELECT url, title, checked_at FROM game_videos WHERE game_id = ?",
                        rs -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)}, game);
        if (saved.isPresent() && saved.get()[0] != null && !saved.get()[0].isBlank()) {
            out.put("url", saved.get()[0]);
            out.put("title", saved.get()[1]);
            return out;
        }
        saved.map(x -> x[2]).ifPresent(c -> out.put("checkedAt", c));
        if (!fetch || f == null || !GoalData.isFinished(f)) {
            return out;
        }
        String url = null, title = null;
        try {
            for (Map<String, Object> v : Json.maps(api.getJson("/videos/match/" + id, Map.of()).get("data"))) {
                String u = Json.text(v.get("url"));
                if (u != null && u.startsWith("https://")) {
                    url = u;
                    title = Json.text(v.get("title"));
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API video for {} failed: {}", id, e.getMessage());
            return out;
        }
        if (game != null) {
            store.update("INSERT OR REPLACE INTO game_videos (game_id, url, title, checked_at) VALUES (?, ?, ?, ?)",
                    game, url, title, Instant.now().toString());
        }
        if (url != null) {
            out.put("url", url);
            out.put("title", title);
        }
        return out;
    }

    private boolean hasOfficial(String id) {
        return timeline.getOrDefault(id, List.of()).stream().anyMatch(e -> "api".equals(e.get("source")));
    }

    /**
     * Swaps the goals and cards the refreshes spotted for GOAL API's own (/fixtures/{id}/events and /cards: real
     * minutes, scorers, assists, penalties). Shots on target, kick-off, HT, 2H and FT stay, and a penalty spotted
     * stays unless an official penalty goal for that side is within 5 minutes (a missed one). Returns true if it got them.
     */
    boolean refreshOfficial(String id) {
        return refreshOfficial(id, new LinkedHashSet<>(PARTS), true);
    }

    /**
     * Reads the given feeds (goals, cards, subs: 1 call each) and, withCommentary, the commentary. While a game is
     * live only the feeds behind the score and stats are read (see behind); the commentary has its own minute.
     */
    boolean refreshOfficial(String id, Set<String> parts, boolean withCommentary) {
        List<Map<String, Object>> official = new ArrayList<>();
        Set<String> kinds = new java.util.HashSet<>();
        try {
            if (parts.contains("goals")) {
                official.addAll(MatchTimeline.officialGoals(api.getJson("/fixtures/" + id + "/events", Map.of())));
                kinds.add("goal");
            }
            if (parts.contains("cards")) {
                official.addAll(MatchTimeline.officialCards(api.getJson("/fixtures/" + id + "/cards", Map.of())));
                kinds.addAll(List.of("yellow", "red"));
            }
            if (parts.contains("subs")) {
                official.addAll(MatchTimeline.officialSubs(api.getJson("/fixtures/" + id + "/substitutions", Map.of())));
                kinds.add("sub");
            }
            Map<String, Object> fx = fixtures.get(id);
            boolean over = fx != null && GoalData.isFinished(fx);
            // the line-ups, once, while it's played: each side's goalkeeper, to name him on the saves the refreshes spot
            // (a finished game loaded by Post-Match has none of those, so no call). Already saved (fetched on the match
            // page): no call; else the whole line-ups from this call are saved too (the Players card's: no extra call)
            if (!over && !keepers.containsKey(id) && keepersTried.add(id)) {
                String[] gk = keepersFor(id);
                if (gk[0] != null || gk[1] != null) {
                    keepers.put(id, gk);
                }
            }
            if (withCommentary) {
                Map<String, Object> body = api.getJson("/fixtures/" + id + "/commentary", Map.of());
                keepCommentary(id, body);
                official.addAll(commentaryMoments(id, body));
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API events for {} failed: {}", id, e.getMessage());
            return false;
        }
        List<Map<String, Object>> list = timeline.computeIfAbsent(id, k -> new ArrayList<>());
        boolean haveOfficial = !official.isEmpty();
        // what was read replaces what we had of it; the commentary's moments stay until the commentary is read again
        list.removeIf(e -> "api".equals(e.get("source")) && ("commentary".equals(e.get("info")) ? withCommentary : kinds.contains(e.get("kind"))));
        if (haveOfficial) {
            // goals and cards spotted from the counts make way for the named ones, for the feeds read that had any
            boolean goalsIn = official.stream().anyMatch(e -> "goal".equals(e.get("kind")));
            boolean cardsIn = official.stream().anyMatch(e -> List.of("yellow", "red").contains(e.get("kind")));
            list.removeIf(e -> !"api".equals(e.get("source"))
                    && ("goal".equals(e.get("kind")) && goalsIn || List.of("yellow", "red").contains(e.get("kind")) && cardsIn));
            // a penalty spotted from the team's count that the commentary names (same side, within 2')
            list.removeIf(e -> "penalty".equals(e.get("kind")) && e.get("player") == null && official.stream().anyMatch(o -> "penalty".equals(o.get("kind"))
                    && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(Json.text(o.get("elapsed"))) - GoalData.num(Json.text(e.get("elapsed")))) <= 2));
            // a shot on target spotted from the player stats that the commentary has too (same side, within 2')
            list.removeIf(e -> "shot".equals(e.get("kind")) && official.stream().anyMatch(o -> "shot".equals(o.get("kind"))
                    && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(Json.text(o.get("elapsed"))) - GoalData.num(Json.text(e.get("elapsed")))) <= 2));
            list.removeIf(e -> "penalty".equals(e.get("kind")) && official.stream().anyMatch(o -> "goal".equals(o.get("kind"))
                    && "Penalty".equalsIgnoreCase(String.valueOf(o.get("info"))) && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(Json.text(o.get("elapsed"))) - GoalData.num(Json.text(e.get("elapsed")))) <= 5));
        }
        list.addAll(official);
        list.sort(Comparator.comparingInt(e -> GoalData.num(Json.text(e.get("order")))));
        return true;
    }

    // ---------------------------------------------------------------- commentary (every minute)

    /** Reads the commentary of each live game in {@code on} that's due (1 call a game), unless calls are running low. */
    void commentaryDue(List<Map<String, Object>> on, Instant now) {
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = fixtures.getOrDefault(id, f0);
            if (!Json.yes(f.get("live"))) {
                continue;
            }
            Instant last = lastCommentary.get(id);
            Duration every = commentaryEvery();
            if (every == null) {
                return;   // Live Commentary: Off
            }
            if (last != null && last.plus(every).isAfter(now)) {
                continue;
            }
            if (quietHalfTime(id, f, last, now)) {
                continue;
            }
            long left = api.remaining();
            if (left >= 0 && left - 1 < reserve) {
                return;   // the stats refresh says so in its warning
            }
            lastCommentary.put(id, now);
            try {
                Map<String, Object> body = api.getJson("/fixtures/" + id + "/commentary", Map.of());
                keepCommentary(id, body);
                List<Map<String, Object>> moments = commentaryMoments(id, body);
                List<Map<String, Object>> list = timeline.computeIfAbsent(id, k -> new ArrayList<>());
                list.removeIf(e -> "commentary".equals(e.get("info")));
                list.addAll(moments);
                list.sort(Comparator.comparingInt(e -> GoalData.num(Json.text(e.get("order")))));
            } catch (RuntimeException e) {
                log.warn("GOAL API commentary for {} failed: {}", id, e.getMessage());
            }
        }
    }

    /**
     * Half time, and the game was already read since it began (last: when it was last read)? Then nothing changes
     * until the second half: no calls. The first read at half time saves the HT bet window and the first half's end.
     */
    boolean quietHalfTime(String id, Map<String, Object> f, Instant last, Instant now) {
        if (!GoalData.isHalfTime(f)) {
            halfTimeFrom.remove(id);
            return false;
        }
        Instant from = halfTimeFrom.computeIfAbsent(id, k -> now);
        return last != null && !last.isBefore(from);
    }

    private List<Map<String, Object>> commentaryMoments(String id, Map<String, Object> body) {
        Map<String, Object> fx = fixtures.get(id);
        return MatchTimeline.commentary(body, fx == null ? null : Json.text(fx.get("home")), fx == null ? null : Json.text(fx.get("away")));
    }

    /** Each game's commentary lines seen so far and their half (see MatchTimeline.commentaryLines). */
    private final Map<String, Map<String, Integer>> commentaryHalves = new java.util.HashMap<>();

    /** 1 while the first half is being played or it's half time, else 2 (for the lines read now). */
    static int phase(Map<String, Object> f) {
        if (f == null) {
            return 2;
        }
        String period = String.valueOf(f.get("period")).toUpperCase(java.util.Locale.ROOT);
        if (GoalData.isHalfTime(f) || period.contains("FIRST") || period.contains("1ST")) {
            return 1;
        }
        if (period.contains("SECOND") || period.contains("2ND") || GoalData.isFinished(f)) {
            return 2;
        }
        int el = GoalData.num(Json.text(f.get("elapsed")));
        return Json.yes(f.get("live")) && el > 0 && el <= 45 ? 1 : 2;
    }

    private void keepCommentary(String id, Map<String, Object> body) {
        Map<String, Object> fx = fixtures.get(id);
        List<Map<String, Object>> lines = MatchTimeline.commentaryLines(body,
                fx == null ? null : Json.text(fx.get("home")), fx == null ? null : Json.text(fx.get("away")),
                phase(fx), commentaryHalves.computeIfAbsent(id, k -> new java.util.HashMap<>()));
        if (!lines.isEmpty() || !commentary.containsKey(id)) {   // an empty answer mid-game: keep what we had
            commentary.put(id, lines);
            commentaryAt.put(id, Instant.now());
        }
    }

    /** The Commentary card: {lines (oldest first), updatedAt, everySeconds}. No API call. */
    public synchronized Map<String, Object> commentary(String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("lines", commentary.getOrDefault(id, List.of()));
        Instant at = commentaryAt.get(id);
        out.put("updatedAt", at == null ? null : at.toString());
        Duration every = commentaryEvery();
        out.put("everySeconds", every == null ? 0 : every.toSeconds());
        out.put("off", every == null);
        return out;
    }

    /** Forget games that kicked off more than a day ago (14 days for games with snapshots). */
    private void prune() {
        Instant now = Instant.now();
        fixtures.values().removeIf(f -> {
            Instant ko = GoalData.instant(f.get("kickoff"));
            Duration keep = snapshots.containsKey(String.valueOf(f.get("id"))) ? KEEP_SNAPSHOTS : Duration.ofDays(1);
            return ko != null && ko.isBefore(now.minus(keep));
        });
        tracked.retainAll(fixtures.keySet());
        stats.keySet().retainAll(fixtures.keySet());
        snapshots.keySet().retainAll(fixtures.keySet());
        timeline.keySet().retainAll(fixtures.keySet());
        lastPlayers.keySet().retainAll(fixtures.keySet());
        commentary.keySet().retainAll(fixtures.keySet());   // kept as long as the game's other live data
        commentaryAt.keySet().retainAll(fixtures.keySet());
    }

    // ---------------------------------------------------------------- saved copy

    /**
     * Writes the games, ticks, latest stats, saved points, timelines and calls left to the live tables (small:
     * rewritten each time), by game (games.id). A GOAL API game not linked to a game isn't saved.
     */
    /** Clear Data (Settings): forget every game and its live data held here, then save that (nothing). */
    @org.springframework.context.event.EventListener
    public synchronized void onCleared(io.github.freid001.localapp.store.Store.DataCleared e) {
        fixtures.clear();
        tracked.clear();
        stats.clear();
        snapshots.clear();
        timeline.clear();
        lastOfficial.clear();
        followedFrom.clear();
        keepers.clear();
        keepersTried.clear();
        lastCommentary.clear();
        halfTimeFrom.clear();
        commentary.clear();
        commentaryAt.clear();
        commentaryHalves.clear();
        lastPlayers.clear();
        following.clear();
        lookedUp.clear();
        tries.clear();
        lastRefresh = null;
        lastList = null;
        warning = null;
        save();
    }

    private void save() {
        try {
            store.transaction(() -> {
                for (String table : new String[] {"live_events", "live_point_stats", "live_points", "live_shooters",
                        "live_commentary", "live_commentary_reads", "live_state"}) {
                    store.update("DELETE FROM " + table);
                }
                Map<String, Long> ids = new LinkedHashMap<>();
                for (String id : fixtures.keySet()) {
                    games.game(Games.GOAL, id).ifPresent(g -> ids.put(id, g));
                }
                List<String> ticks = new ArrayList<>(tracked);
                for (Map<String, Object> f : fixtures.values()) {
                    String id = String.valueOf(f.get("id"));
                    if (!ids.containsKey(id)) {
                        continue;
                    }
                    int tick = ticks.indexOf(id);
                    store.update("INSERT OR REPLACE INTO live_state (game_id, league_id, status, live, minute, elapsed, extra, "
                            + "period, home_score, away_score, ht_home, ht_away, updated_at, ticked) "
                            + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                            ids.get(id), GoalData.text(f, "leagueId"), GoalData.text(f, "status"), Json.yes(f.get("live")),
                            GoalData.text(f, "minute"), whole(f.get("elapsed")), whole(f.get("extra")), GoalData.text(f, "period"),
                            whole(f.get("homeScore")), whole(f.get("awayScore")), whole(f.get("htHome")), whole(f.get("htAway")),
                            GoalData.text(f, "updatedAt"), tick < 0 ? null : tick + 1);
                }
                stats.forEach((id, st) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    savePoint(game, "LIVE", GoalData.text(st, "minute"), null, null, st.get("xg"), Json.yes(st.get("final")),
                            GoalData.text(st, "updatedAt"), st.get("rows"));
                    for (String side : new String[] {"home", "away"}) {
                        int n = 0;
                        for (Map<String, Object> pl : Json.maps(st.get(side + "Players"))) {
                            store.update("INSERT INTO live_shooters (game_id, side, position, name, shots, on_target, goals) "
                                    + "VALUES (?, ?, ?, ?, ?, ?, ?)", game, side, n++, GoalData.text(pl, "name"),
                                    pl.get("shots"), pl.get("onTarget"), pl.get("goals"));
                        }
                    }
                });
                snapshots.forEach((id, byPeriod) -> byPeriod.forEach((period, snap) -> {
                    Long game = ids.get(id);
                    if (game != null) {
                        savePoint(game, period, null, whole(snap.get("homeScore")), whole(snap.get("awayScore")), snap.get("xg"),
                                null, GoalData.text(snap, "savedAt"), snap.get("rows"));
                    }
                }));
                timeline.forEach((id, list) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    int seq = 0;
                    for (Map<String, Object> e : list) {
                        store.update("INSERT INTO live_events (game_id, seq, kind, side, player, assist, info, score, minute, "
                                + "half, elapsed, sort_order, source, seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                                game, seq++, GoalData.text(e, "kind"), GoalData.text(e, "side"), GoalData.text(e, "player"),
                                GoalData.text(e, "assist"), GoalData.text(e, "info"), GoalData.text(e, "score"), GoalData.text(e, "minute"),
                                e.get("half"), e.get("elapsed"), e.get("order"), GoalData.text(e, "source"), GoalData.text(e, "at"));
                    }
                });
                // the commentary: its lines, and when it was last read
                commentary.forEach((id, lines) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    int seq = 0;
                    for (Map<String, Object> l : lines) {
                        store.update("INSERT INTO live_commentary (game_id, seq, clock, half, minute, sort_order, side, player, "
                                + "kind, text) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                                game, seq++, GoalData.text(l, "clock"), l.get("half"), GoalData.text(l, "minute"), l.get("sec"),
                                GoalData.text(l, "side"), GoalData.text(l, "player"), GoalData.text(l, "kind"), GoalData.text(l, "text"));
                    }
                    Instant read = commentaryAt.get(id);
                    if (read != null) {
                        store.update("INSERT INTO live_commentary_reads (game_id, read_at) VALUES (?, ?)", game, read.toString());
                    }
                });
                store.update("DELETE FROM live_follow");
                for (Long game : following) {
                    store.update("INSERT OR REPLACE INTO live_follow (game_id) VALUES (?)", game);
                }
                remember("live", lastRefresh);
                remember("live-list", lastList);
                if (!api.usage().isEmpty()) {
                    store.saveUsage("goal-api", api.usage());
                }
            });
        } catch (RuntimeException e) {
            log.warn("Couldn't save Live Stats: {}", e.getMessage());
        }
    }

    /** One point's numbers (LIVE: the latest) and its stat rows: numbers as numbers, "56%" as 56 with its unit. */
    private void savePoint(long game, String point, String minute, Long homeScore, Long awayScore, Object xg, Boolean fin,
                           String savedAt, Object rows) {
        List<?> x = xg instanceof List<?> l && l.size() == 2 ? l : null;
        store.update("INSERT OR REPLACE INTO live_points (game_id, point, minute, home_score, away_score, xg_home, xg_away, "
                + "final, saved_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", game, point, minute, homeScore, awayScore,
                x == null ? null : x.get(0), x == null ? null : x.get(1), fin, savedAt);
        int position = 0;
        for (Map<String, Object> r : Json.maps(rows)) {
            String home = GoalData.text(r, "home"), away = GoalData.text(r, "away");
            store.update("INSERT INTO live_point_stats (game_id, point, position, stat, home, away, unit) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    game, point, position++, GoalData.text(r, "label"), statNumber(home), statNumber(away),
                    home != null && home.contains("%") ? "%" : null);
        }
    }

    static Double statNumber(String v) {
        try {
            return v == null || v.isBlank() ? null : Double.valueOf(v.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A stat as the pages show it: xG to 2 places, counts whole, the unit after ("56%"). */
    static String statText(String label, Double v, String unit) {
        if (v == null) {
            return null;
        }
        String n = label != null && label.startsWith("xG") ? String.format(java.util.Locale.ROOT, "%.2f", v)
                : v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v);
        return unit == null ? n : n + unit;
    }

    private void remember(String name, Instant when) {
        if (when == null) {
            store.update("DELETE FROM refreshes WHERE name = ?", name);
        } else {
            store.markRefreshed(name, when);
        }
    }

    /** Reads the live tables back (after a restart). */
    private void load() {
        Map<Long, String> fixtureOf = new LinkedHashMap<>();   // games.id -> GOAL API's id
        for (Map<String, Object> f : store.query("SELECT s.*, x.source_id AS fixture_id, g.competition, g.kickoff_at, "
                + "COALESCE(h.short_name, h.name) AS home, COALESCE(a.short_name, a.name) AS away FROM live_state s "
                + "JOIN games g ON g.id = s.game_id JOIN game_sources x ON x.game_id = s.game_id AND x.source = 'goal' "
                + "JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id ORDER BY g.kickoff_at", rs -> {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("gameId", rs.getLong("game_id"));
            g.put("id", rs.getString("fixture_id"));
            g.put("tournament", Competitions.tournament(rs.getString("competition")));
            g.put("leagueId", rs.getString("league_id"));
            Instant ko = GoalData.instant(rs.getString("kickoff_at"));
            g.put("date", ko == null ? null : LocalDate.ofInstant(ko, UK).toString());
            g.put("kickoff", rs.getString("kickoff_at"));
            g.put("home", rs.getString("home"));
            g.put("away", rs.getString("away"));
            g.put("homeScore", text(Store.longOrNull(rs, "home_score")));
            g.put("awayScore", text(Store.longOrNull(rs, "away_score")));
            g.put("status", rs.getString("status"));
            g.put("live", rs.getInt("live") == 1);
            g.put("minute", rs.getString("minute"));
            g.put("elapsed", text(Store.longOrNull(rs, "elapsed")));
            g.put("extra", text(Store.longOrNull(rs, "extra")));
            g.put("period", rs.getString("period"));
            g.put("htHome", text(Store.longOrNull(rs, "ht_home")));
            g.put("htAway", text(Store.longOrNull(rs, "ht_away")));
            g.put("updatedAt", rs.getString("updated_at"));
            g.put("ticked", Store.longOrNull(rs, "ticked"));
            return g;
        })) {
            fixtureOf.put((Long) f.remove("gameId"), String.valueOf(f.get("id")));
            fixtures.put(String.valueOf(f.get("id")), f);
        }
        fixtures.values().stream().filter(f -> f.get("ticked") != null)
                .sorted(Comparator.comparingLong(f -> (Long) f.get("ticked")))
                .forEach(f -> tracked.add(String.valueOf(f.get("id"))));
        fixtures.values().forEach(f -> f.remove("ticked"));
        for (Map<String, Object> p : store.query("SELECT * FROM live_points ORDER BY game_id", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("point", rs.getString("point"));
            Double h = Store.doubleOrNull(rs, "xg_home"), a = Store.doubleOrNull(rs, "xg_away");
            if (h != null && a != null) {
                m.put("xg", List.of(h, a));
            }
            m.put("minute", rs.getString("minute"));
            m.put("homeScore", text(Store.longOrNull(rs, "home_score")));
            m.put("awayScore", text(Store.longOrNull(rs, "away_score")));
            m.put("final", rs.getInt("final") == 1);
            m.put("savedAt", rs.getString("saved_at"));
            return m;
        })) {
            long game = (Long) p.get("game");
            String id = fixtureOf.get(game), point = String.valueOf(p.get("point"));
            if (id == null) {
                continue;
            }
            List<Map<String, Object>> rows = store.query("SELECT stat, home, away, unit FROM live_point_stats "
                    + "WHERE game_id = ? AND point = ? ORDER BY position", rs -> GoalData.row(rs.getString(1),
                            statText(rs.getString(1), Store.doubleOrNull(rs, "home"), rs.getString(4)),
                            statText(rs.getString(1), Store.doubleOrNull(rs, "away"), rs.getString(4))), game, point);
            if ("LIVE".equals(point)) {
                Map<String, Object> st = new LinkedHashMap<>();
                if (p.get("xg") != null) {
                    st.put("xg", p.get("xg"));
                }
                st.put("minute", p.get("minute"));
                st.put("final", p.get("final"));
                st.put("updatedAt", p.get("savedAt"));
                st.put("rows", rows);
                for (String side : new String[] {"home", "away"}) {
                    st.put(side + "Players", store.query("SELECT * FROM live_shooters WHERE game_id = ? AND side = ? ORDER BY position",
                            rs -> {
                                Map<String, Object> pl = new LinkedHashMap<>();
                                pl.put("name", rs.getString("name"));
                                pl.put("shots", rs.getInt("shots"));
                                pl.put("onTarget", rs.getInt("on_target"));
                                pl.put("goals", rs.getInt("goals"));
                                return pl;
                            }, game, side));
                }
                stats.put(id, st);
            } else {
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("period", point);
                snap.put("homeScore", p.get("homeScore"));
                snap.put("awayScore", p.get("awayScore"));
                snap.put("xg", p.get("xg"));
                snap.put("rows", rows);
                snap.put("savedAt", p.get("savedAt"));
                snapshots.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(point, snap);
            }
        }
        for (Map<String, Object> e : store.query("SELECT * FROM live_events ORDER BY game_id, seq", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("kind", rs.getString("kind"));
            m.put("side", rs.getString("side"));
            m.put("player", rs.getString("player"));
            m.put("assist", rs.getString("assist"));
            m.put("info", rs.getString("info"));
            m.put("source", rs.getString("source"));
            m.put("score", rs.getString("score"));
            m.put("minute", rs.getString("minute"));
            m.put("half", rs.getInt("half"));
            m.put("elapsed", rs.getInt("elapsed"));
            m.put("order", rs.getInt("sort_order"));
            m.put("at", rs.getString("seen_at"));
            return m;
        })) {
            String id = fixtureOf.get((Long) e.remove("game"));
            if (id != null) {
                timeline.computeIfAbsent(id, k -> new ArrayList<>()).add(e);
            }
        }
        for (Map<String, Object> l : store.query("SELECT * FROM live_commentary ORDER BY game_id, seq", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("clock", rs.getString("clock"));
            m.put("half", rs.getInt("half"));
            m.put("minute", rs.getString("minute"));
            m.put("sec", rs.getInt("sort_order"));
            m.put("side", rs.getString("side"));
            m.put("player", rs.getString("player"));
            m.put("kind", rs.getString("kind"));
            m.put("text", rs.getString("text"));
            return m;
        })) {
            String id = fixtureOf.get((Long) l.remove("game"));
            if (id != null) {
                commentary.computeIfAbsent(id, k -> new ArrayList<>()).add(l);
            }
        }
        commentary.values().forEach(MatchTimeline::stoppageMarks);   // (lines saved before: Full time as "FT")
        store.query("SELECT game_id, read_at FROM live_commentary_reads", rs -> {
            String id = fixtureOf.get(rs.getLong("game_id"));
            Instant at = GoalData.instant(rs.getString("read_at"));
            if (id != null && at != null) {
                commentaryAt.put(id, at);
            }
            return null;
        });
        following.addAll(store.query("SELECT f.game_id FROM live_follow f JOIN games g ON g.id = f.game_id ORDER BY g.kickoff_at",
                rs -> rs.getLong(1)));
        lastRefresh = store.refreshedAt("live").orElse(null);
        lastList = store.refreshedAt("live-list").orElse(null);
        store.usage("goal-api").ifPresent(api::restoreUsage);
        prune();
    }

}
