package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.Executor;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.clockworkcastle.quartermaster.json.Json;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.LiveRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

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
    static final Duration KICK_OFF_RETRY = Duration.ofMinutes(1);   // kicked off, GOAL API not saying so yet: re-checked this often
    static final Duration KICK_OFF_WINDOW = Duration.ofMinutes(10); // ... for this long after the kick-off time at most
    /** Timeline order of snapshots. */
    static final List<String> PERIODS = List.of("30", "HT", "60", "80", "FT");

    private final GoalApiClient api;
    private final Store store;
    private final LiveRepository saved;   // the live tables (saved after each change, read back after a restart)
    private final GameRepository games;
    private final GoalMedia media;   // line-ups and highlights
    private final Map<String, String> leagues;   // our tournament key -> GOAL API league id
    private final int refreshMinutes, maxGames, reserve;
    /** Everything held in memory, and its saved copy (LiveState). */
    private final LiveState kept;
    /** The commentary: read, kept, its moments (LiveCommentary). */
    private final LiveCommentary comments;
    /** GOAL API's games, linked to ours, and the id look-ups (LiveFixtures). */
    private final LiveFixtures fixturesPart;
    /** Ticks, the minute each game was picked up at, games followed before GOAL API lists them (LiveFollowing). */
    private final LiveFollowing follows;
    /** Each game's events: spotted between refreshes and GOAL API's own (LiveTimeline). */
    private final LiveTimeline timelinePart;

    /** How long after a bet window's minute it's still saved (a refresh can come a few minutes late). */
    static final int WINDOW_GRACE = 5;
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
    Instant lastRefresh;   // package-private: the kick-off refresh test sets it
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

    private SettingsService settings;   // Live Refresh, picked in Settings

    @Autowired(required = false)
    public void setSettings(SettingsService settings) {
        this.settings = settings;
    }

    /** Minutes between refreshes of followed games: Settings' Live Refresh, else goal-api.refresh-minutes. */
    int refreshMinutes() {
        return settings != null ? settings.liveRefreshMinutes() : refreshMinutes;
    }

    @Autowired
    public LiveService(GoalApiClient api, GoalApiProperties props, Store store,
                       GameRepository games, MediaRepository mediaRepository, LiveRepository saved) {
        this.api = api;
        this.store = store;
        this.saved = saved;
        this.games = games;
        this.leagues = props.leagues();
        this.refreshMinutes = Math.max(1, props.refreshMinutes());
        this.maxGames = props.maxGames();
        this.reserve = props.reserveCalls();
        this.kept = new LiveState(api, store, saved, games);
        this.comments = new LiveCommentary(api, kept, reserve, this::commentaryEvery);
        this.fixturesPart = new LiveFixtures(api, kept, games, saved, leagues);
        this.follows = new LiveFollowing(kept, games, fixturesPart, leagues, maxGames);
        this.media = new GoalMedia(api, store, mediaRepository, games, this::goalFixture, this::finishedFixture);
        this.timelinePart = new LiveTimeline(api, kept, media, comments, () -> clock.get());
        lastRefresh = kept.load();
    }

    /** Tests: the repositories on this Store. */
    public LiveService(GoalApiClient api, GoalApiProperties props, Store store) {
        this(api, props, store, new GameRepository(store),
                new MediaRepository(JdbcClient.create(store.dataSource())), new LiveRepository(store));
    }

    /** Tests: goal-api's leagues from these settings, the limits as given. */
    public LiveService(GoalApiClient api, Environment env, Store store, int refreshMinutes, int maxGames, int reserve) {
        this(api, GoalApiProperties.from(env)
                .with(refreshMinutes, maxGames, reserve), store);
    }

    // background work (a refresh straight away): Spring's task executor; tests, a virtual thread
    private Executor tasks = Thread::startVirtualThread;

    @Autowired(required = false)
    public void setTasks(@Qualifier("applicationTaskExecutor") Executor tasks) {
        this.tasks = tasks;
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
        out.put("listedAt", Json.text(kept.lastList));
        out.put("watching", !active(Instant.now()).isEmpty());
        out.put("warning", kept.warning);
        out.put("tracked", new ArrayList<>(kept.tracked));
        out.put("following", kept.following.stream().map(fixturesPart::followed).flatMap(Optional::stream).toList());
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> f : kept.fixtures.values()) {
            Map<String, Object> copy = new LinkedHashMap<>(f);
            copy.put("saved", kept.snapshots.containsKey(String.valueOf(f.get("id"))));
            copy.put("eventId", fixturesPart.eventId(String.valueOf(f.get("id"))));
            copy.put("gameId", games.game(GameRepository.GOAL, String.valueOf(f.get("id"))).orElse(null));   // our game (the pages' id)
            list.add(copy);
        }
        list.sort(Comparator.comparing(f -> String.valueOf(f.get("kickoff"))));
        out.put("fixtures", list);
        return out;
    }

    /** Reads a game's official events again (see refreshOfficial) and saves them; then the game as match() gives it. */
    public synchronized Map<String, Object> refreshEvents(String id) {
        if (!kept.fixtures.containsKey(id)) {
            throw new IllegalArgumentException("No such game: " + id);
        }
        if (refreshOfficial(id)) {
            kept.lastOfficial.put(id, Instant.now());
            save();
        }
        return match(id);
    }

    /** One game's summary and its latest stats (null if none yet). */
    public synchronized Map<String, Object> match(String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("fixture", kept.fixtures.get(id));
        out.put("tracked", kept.tracked.contains(id));
        out.put("stats", kept.stats.get(id));
        out.put("snapshots", snapshotList(id));
        out.put("events", kept.timeline.getOrDefault(id, List.of()));
        out.put("lastRefresh", Json.text(lastRefresh));
        out.put("refreshMinutes", refreshMinutes());
        return out;
    }

    // ---------------------------------------------------------------- pop-up actions

    /** Today's games in our competitions: 1 call per competition, reused for 3 hours. */
    public synchronized Map<String, Object> loadFixtures(boolean force) {
        if (force || kept.lastList == null || kept.lastList.plus(LIST_TTL).isBefore(Instant.now())) {
            LocalDate today = LocalDate.now(UK);
            Map<String, String> params = Map.of("from", today.toString(), "to", today.toString());
            List<String> failed = new ArrayList<>();
            for (Map.Entry<String, String> l : leagues.entrySet()) {
                try {
                    for (Map<String, Object> f : GoalData.list(api.getJson("/leagues/" + l.getValue() + "/fixtures", params))) {
                        fixturesPart.put(GoalData.summary(f, l.getKey()));
                    }
                } catch (RuntimeException e) {
                    failed.add(l.getKey());
                    log.warn("GOAL API fixtures for {} failed: {}", l.getKey(), e.getMessage());
                }
            }
            kept.prune();
            kept.lastList = Instant.now();
            kept.warning = failed.isEmpty() ? null : "Couldn't load games for: " + String.join(", ", failed);
            save();
        }
        return state();
    }

    /** Saves the ticked games (unknown ids are ignored, at most max-games). Refreshes now if any is on. */
    public Map<String, Object> track(List<String> ids) {
        boolean refreshNow;
        synchronized (this) {
            List<String> before = new ArrayList<>(kept.tracked);
            kept.tracked.clear();
            for (String id : ids) {
                if (kept.fixtures.containsKey(id) && kept.tracked.size() < maxGames) {
                    kept.tracked.add(id);
                    if (!before.contains(id)) {
                        follows.pickedUp(id);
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
            tasks.execute(this::tick);
        }
        return state();
    }

    /**
     * Follows a game live from the match page (its play button), even days ahead: on match day it's looked up in
     * GOAL API (1 call per competition and day) and ticked, then refreshed and saved at 30', HT, 60', 80' and FT.
     * A game GOAL API already lists is ticked straight away. id: our game id (games.id), or The Odds API's id for it.
     */
    public Map<String, Object> follow(String id) {
        boolean refreshNow;
        synchronized (this) {
            long game = fixturesPart.gameOf(id);
            String known = fixturesPart.fixtureOf(game);
            if (known != null) {
                follows.addTracked(known);
            } else if (kept.following.add(game)) {
                resolveFollowing(Instant.now());
            }
            // a game that's already on (▶ pressed after kick-off): refreshed now, not at the next 2-minute refresh,
            // so the Live card shows in seconds (the saved game still said "not started" until then)
            String now = fixturesPart.fixtureOf(game);
            refreshNow = now != null && active(Instant.now()).stream().anyMatch(f -> now.equals(String.valueOf(f.get("id"))));
            if (refreshNow) {
                lastRefresh = null;
            }
            save();
        }
        if (refreshNow) {
            tasks.execute(this::tick);
        }
        return state();
    }

    /** Stops following a game (from the match page): unticks it, or forgets it if it isn't listed yet. */
    public synchronized Map<String, Object> unfollow(String id) {
        fixturesPart.gameByAny(id).ifPresent(game -> {
            kept.following.remove(game);
            String known = fixturesPart.fixtureOf(game);
            if (known != null) {
                kept.tracked.remove(known);
            }
        });
        save();
        return state();
    }

    /** Whether a bet window was reached while the game was followed: LiveFollowing.followedBy. */
    boolean followedBy(String id, String point) {
        return follows.followedBy(id, point);
    }

    /** Ticks followed games that are on today: LiveFollowing.resolveFollowing. */
    void resolveFollowing(Instant now) {
        follows.resolveFollowing(now);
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
        long game = fixturesPart.gameOf(eventId);
        String tournament = fixturesPart.tournamentOf(game);
        Map<String, Object> g = games.get(game).orElseThrow();
        String date = LocalDate.ofInstant(GoalData.instant(g.get("kickoffAt")), UK).toString();
        String known = games.sourceId(game, GameRepository.GOAL).orElse(null);
        if (known != null && !kept.fixtures.containsKey(known) && "FINISHED".equals(g.get("status")) && g.get("homeGoals") != null) {
            fixturesPart.put(fixturesPart.savedFixture(known, game, g, tournament, date));   // no look-up: the game as Refresh Matches saved it
        }
        String id = fixturesPart.fixtureOf(game);
        if (id == null) {
            fixturesPart.loadDay(tournament, leagues.get(tournament), date);
            id = fixturesPart.fixtureOf(game);
        }
        if (id == null) {
            throw new IllegalArgumentException("Couldn't find this game on " + date + " in GOAL API.");
        }
        loadStats(id, kept.fixtures.get(id));
        kept.tracked.add(id);
        withCommentary = withCommentary && (settings == null || settings.liveCommentary());   // Live Commentary off: not read
        if (events || withCommentary) {
            if (refreshOfficial(id, events ? new LinkedHashSet<>(LiveTimeline.PARTS) : new LinkedHashSet<>(), withCommentary)) {
                kept.lastOfficial.put(id, Instant.now());
            }
        }
        save();
        return match(id);
    }

    /** One game's stats (1 call), saved as its latest stats plus HT and FT points where it's got that far. */
    private void loadStats(String id, Map<String, Object> f) {
        Map<String, Object> body = api.getJson("/fixtures/" + id + "/statistics", Map.of());
        Map<String, Object> s = GoalData.computeStats(body);
        s.put("minute", f.get("minute"));
        s.put("final", GoalData.isFinished(f));
        kept.stats.put(id, s);
        Map<String, Object> match = Json.map(Json.map(body.get("data")).get("match"));
        List<Map<String, Object>> firstHalf = Json.maps(match.get("firstHalf"));
        boolean pastHalfTime = GoalData.isFinished(f)
                || String.valueOf(f.get("period")).toUpperCase().matches(".*(HALF_TIME|SECOND|2ND).*");
        if (!firstHalf.isEmpty() && pastHalfTime && f.get("htHome") != null) {
            putSnapshot(id, "HT", f.get("htHome"), f.get("htAway"), GoalData.statsFromRows(firstHalf));
        }
        if (GoalData.isFinished(f)) {
            putSnapshot(id, "FT", f.get("homeScore"), f.get("awayScore"), GoalData.statsFromRows(Json.maps(match.get("fullTime"))));
            fixturesPart.saveResult(id, f);
        }
    }

    public static Long whole(Object o) {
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
            Optional<Long> game = fixturesPart.gameByAny(Json.text(g.get("gameId") != null ? g.get("gameId") : g.get("eventId")));
            String tournament = game.map(fixturesPart::tournamentOf).orElse(null);
            String league = tournament == null ? null : leagues.get(tournament);
            Instant ko = game.flatMap(games::get).map(x -> GoalData.instant(x.get("kickoffAt"))).orElse(null);
            if (league == null || ko == null) {
                missing.add(name);
                continue;
            }
            String date = LocalDate.ofInstant(ko, UK).toString();
            if (fixturesPart.fixtureOf(game.get()) == null && days.add(league + "|" + date)) {
                try {
                    calls++;
                    fixturesPart.loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    log.warn("GOAL API games for {} on {} failed: {}", tournament, date, e.getMessage());
                }
            }
            String id = fixturesPart.fixtureOf(game.get());
            if (id == null || !GoalData.isFinished(kept.fixtures.get(id))) {
                missing.add(name);
                continue;
            }
            if (kept.snapshots.getOrDefault(id, Map.of()).containsKey("FT")) {
                skipped++;
                continue;
            }
            try {
                calls++;
                loadStats(id, kept.fixtures.get(id));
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
        kept.snapshots.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(period, snap);
    }

    /** A game's snapshots in timeline order. */
    private List<Map<String, Object>> snapshotList(String id) {
        Map<String, Map<String, Object>> byPeriod = kept.snapshots.getOrDefault(id, Map.of());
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
        ApiCalls.job("Live refresh", this::refresh);   // traced under this name (the template's Tracing)
    }

    private void refresh() {
        Instant now = Instant.now();
        if (!kept.following.isEmpty()) {
            int before = kept.following.size();
            resolveFollowing(now);
            if (kept.following.size() != before) {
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
        if (lastRefresh != null && lastRefresh.plus(Duration.ofMinutes(refreshMinutes())).isAfter(now)
                && !kickOffDue(on, now)) {
            return;
        }
        long left = api.remaining();
        int needed = (int) on.stream().map(f -> f.get("leagueId")).distinct().count() + on.size();
        if (left >= 0 && left - needed < reserve) {
            kept.warning = "Paused: only " + left + " GOAL API calls left today (keeping " + reserve + " spare).";
            lastRefresh = now;
            save();
            return;
        }
        kept.warning = null;
        // 1) Scores, minutes and status: one call per competition and day.
        Map<String, Map<String, Object>> before = new LinkedHashMap<>();   // each game as it was, for the timeline
        for (Map<String, Object> f : on) {
            before.put(String.valueOf(f.get("id")), kept.fixtures.get(String.valueOf(f.get("id"))));
        }
        Set<String> done = new LinkedHashSet<>();
        for (Map<String, Object> f : on) {
            String league = String.valueOf(f.get("leagueId")), date = String.valueOf(f.get("date"));
            if (done.add(league + "|" + date)) {
                try {
                    String tournament = String.valueOf(f.get("tournament"));
                    fixturesPart.loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    kept.warning = "Last refresh had errors: " + e.getMessage();
                    log.warn("GOAL API scores failed: {}", e.getMessage());
                }
            }
        }
        // 2) Match stats for each ticked game that is live, plus once more when it has just finished.
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = kept.fixtures.getOrDefault(id, f0);
            boolean live = Json.yes(f.get("live")) && !GoalData.isOff(f);   // suspended: only the scores call, to see it restart
            boolean finishedNeedsFinal = GoalData.isFinished(f) && !(kept.stats.get(id) != null && Json.yes(kept.stats.get(id).get("final")));
            if (!live && !finishedNeedsFinal) {
                continue;
            }
            Map<String, Object> had = kept.stats.get(id);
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
                Map<String, Object> prev = kept.stats.get(id);
                if (GoalData.rowCount(s) == 0 && GoalData.rowCount(prev) > 0) {
                    s.put("rows", prev.get("rows"));
                    s.put("xg", prev.get("xg"));
                    s.put("stale", true);
                    log.info("GOAL API sent no stats for {} at {}': kept the last ones.", id, f.get("minute"));
                }
                @SuppressWarnings("unchecked")
                Map<String, List<Map<String, Object>>> all = (Map<String, List<Map<String, Object>>>) s.remove("allPlayers");
                timelinePart.addEvents(id, before.get(id), f, kept.stats.get(id), s, all);
                kept.stats.put(id, s);
                saveTimelinePoints(id, f, body, s);
            } catch (RuntimeException e) {
                kept.warning = "Last refresh had errors: " + e.getMessage();
                log.warn("GOAL API stats for {} failed: {}", id, e.getMessage());
            }
        }
        // 3) The commentary in the same refresh as the stats, so the Timeline and Stats tabs are from the same moment:
        // a game whose commentary was read at another time (followed part way, a kick-off check) is read now, and
        // from then on both come together (same interval: no extra calls once they're in step)
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = kept.fixtures.getOrDefault(id, f0);
            if (!now.equals(kept.lastCommentary.get(id)) && !GoalData.isHalfTime(f)) {
                kept.lastCommentary.remove(id);
            }
        }
        commentaryDue(on, now);
        lastRefresh = now;
        save();
    }

    /**
     * Saves the timeline points a game has reached, once each: 30', 60' and 80' from the stats so far,
     * HT from the first-half stats once it's past half-time, FT from the full-time stats when it's finished.
     */
    void saveTimelinePoints(String id, Map<String, Object> f, Map<String, Object> body, Map<String, Object> s) {
        Map<String, Map<String, Object>> have = kept.snapshots.getOrDefault(id, Map.of());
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
            fixturesPart.saveResult(id, f);
        }
        String point = MatchTimeline.pointFor(f);
        if (point != null && !kept.snapshots.getOrDefault(id, Map.of()).containsKey(point) && followedBy(id, point)) {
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

    /**
     * A refresh at kick-off, not at the next Data Refresh: a ticked game whose kick-off time has passed but that's still
     * saved as not started is refreshed at once, then each minute until GOAL API marks it live (it's often a minute or
     * so late), for up to 10 minutes: 1 call for its competition each time.
     */
    boolean kickOffDue(List<Map<String, Object>> on, Instant now) {
        for (Map<String, Object> f : on) {
            Instant ko = GoalData.instant(f.get("kickoff"));
            // only the first minutes after kick-off: a game that kicks off late (or GOAL API's kick-off time is wrong)
            // goes back to the Data Refresh then, not a call a minute for hours. A new kick-off time GOAL API gives is
            // saved by each refresh, so a delayed game gets its own kick-off check at the new time.
            boolean waiting = ko != null && !now.isBefore(ko) && now.isBefore(ko.plus(KICK_OFF_WINDOW))
                    && !Json.yes(f.get("live")) && !GoalData.isFinished(f);
            if (waiting && (lastRefresh == null || lastRefresh.isBefore(ko) || !lastRefresh.plus(KICK_OFF_RETRY).isAfter(now))) {
                return true;
            }
        }
        return false;
    }

    /** Ticked games that are about to start or being played (and not finished with final stats). */
    private List<Map<String, Object>> active(Instant now) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String id : kept.tracked) {
            Map<String, Object> f = kept.fixtures.get(id);
            if (f == null) {
                continue;
            }
            Instant ko = GoalData.instant(f.get("kickoff"));
            if (ko == null || now.isBefore(ko.minus(BEFORE)) || now.isAfter(ko.plus(AFTER))) {
                continue;
            }
            if (GoalData.isStopped(f)) {
                continue;   // cancelled, postponed or abandoned: no more calls. Suspended stays on: it may restart.
            }
            if (GoalData.isStuck(f, now)) {
                continue;   // GOAL API never marked it finished: still "90+" over 2¼ hours after kick-off
            }
            Map<String, Object> s = kept.stats.get(id);
            if (GoalData.isFinished(f) && s != null && Json.yes(s.get("final"))) {
                continue;
            }
            out.add(f);
        }
        return out;
    }

    // ---------------------------------------------------------------- timeline (goals, cards, shots on target...)

    /** The time now (tests move it on). */
    Supplier<Instant> clock = Instant::now;

    /** The feeds behind what the score and the stats say: LiveTimeline.behind. */
    Set<String> behind(String id, Map<String, Object> f, Map<String, Object> st) {
        return timelinePart.behind(id, f, st);
    }

    /** Tests: the commentary as if just read (lines in MatchTimeline.commentaryLines' shape). */
    void useCommentary(String id, List<Map<String, Object>> lines) {
        comments.use(id, lines);
    }

    // ---------------------------------------------------------------- line-ups and highlights (GoalMedia)

    /** One of our games' line-ups as saved (no call): see GoalMedia.lineups. */
    public synchronized Map<String, Object> lineups(long game) {
        return media.lineups(game);
    }

    /** Fetches a game's line-ups now, as asked (1 call, or 2 when its GOAL API id isn't known yet): GoalMedia. */
    public synchronized Map<String, Object> fetchLineups(long game) {
        return media.fetchLineups(game);
    }

    /** A finished game's highlights video as saved (no call): {url, title}, or {} if there's none. */
    public Map<String, Object> highlights(String id) {
        return media.highlights(id, false);
    }

    /** fetch: true asks GOAL API now (1 call, as asked on the match page), a finished game only: GoalMedia. */
    public Map<String, Object> highlights(String id, boolean fetch) {
        return media.highlights(id, fetch);
    }

    /** Our game's GOAL API fixture id: as linked, else from its day's games (1 call); null if GOAL API hasn't it. */
    private synchronized String goalFixture(long game) {
        String id = games.sourceId(game, GameRepository.GOAL).orElse(null);
        if (id != null) {
            return id;
        }
        Instant kickoff = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
        String tournament = fixturesPart.tournamentOf(game);
        if (kickoff == null || tournament == null || !leagues.containsKey(tournament)) {
            throw new IllegalArgumentException("No GOAL API league for this game's competition.");
        }
        fixturesPart.loadDay(tournament, leagues.get(tournament), LocalDate.ofInstant(kickoff, UK).toString());
        return fixturesPart.fixtureOf(game);
    }

    /** Whether a GOAL API fixture is finished, as listed. */
    private synchronized boolean finishedFixture(String id) {
        Map<String, Object> f = kept.fixtures.get(id);
        return f != null && GoalData.isFinished(f);
    }

    /** GOAL API's own goals, cards and subs for a game: LiveTimeline.refreshOfficial. */
    boolean refreshOfficial(String id) {
        return timelinePart.refreshOfficial(id);
    }

    /** The given feeds and, withCommentary, the commentary: LiveTimeline.refreshOfficial. */
    boolean refreshOfficial(String id, Set<String> parts, boolean withCommentary) {
        return timelinePart.refreshOfficial(id, parts, withCommentary);
    }

    // ---------------------------------------------------------------- commentary (every minute)

    /** Reads the commentary of each live game in {@code on} that's due: LiveCommentary.due. */
    void commentaryDue(List<Map<String, Object>> on, Instant now) {
        comments.due(on, now);
    }

    /** Half time and already read since it began: no calls until the second half (LiveCommentary.quietHalfTime). */
    boolean quietHalfTime(String id, Map<String, Object> f, Instant last, Instant now) {
        return comments.quietHalfTime(id, f, last, now);
    }


    /** The Commentary card: {lines (oldest first), updatedAt, everySeconds, off}. No API call. */
    public synchronized Map<String, Object> commentary(String id) {
        return comments.card(id);
    }


    // ---------------------------------------------------------------- saved copy

    /** Clear Data (Settings): forget every game and its live data held here, then save that (nothing). */
    /** Writes what's held to the live tables (LiveState.save), with the last refresh's time. */
    private void save() {
        kept.save(lastRefresh);
    }

    @EventListener
    public synchronized void onCleared(Store.DataCleared e) {
        kept.clear();
        lastRefresh = null;
        save();
    }


    public static Double statNumber(String v) {
        try {
            return v == null || v.isBlank() ? null : Double.valueOf(v.replace("%", "").trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** A stat as the pages show it: xG to 2 places, counts whole, the unit after ("56%"). */
    public static String statText(String label, Double v, String unit) {
        if (v == null) {
            return null;
        }
        String n = label != null && label.startsWith("xG") ? String.format(Locale.ROOT, "%.2f", v)
                : v == Math.rint(v) ? String.valueOf(v.longValue()) : String.valueOf(v);
        return unit == null ? n : n + unit;
    }



}
