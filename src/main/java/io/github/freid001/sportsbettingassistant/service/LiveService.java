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

import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.LiveRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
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
 * <p>
 * Split by job (split-live-service): {@link LiveState} (what's held and saved), {@link LiveFixtures} (GOAL API's games
 * and the id look-ups), {@link LiveFollowing} (ticks), {@link LiveTimeline} (events), {@link LiveCommentary} and
 * {@link LiveRefresher} (the scheduled refresh); line-ups and highlights are {@link GoalMedia}. This class is the
 * one entry point and holds the <b>one lock</b>: every public method is {@code synchronized} on it, and the parts are
 * only ever called from inside those methods, so they need no locking of their own.
 */
@Service
public class LiveService {

    private static final Logger log = LoggerFactory.getLogger(LiveService.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");
    /** How long the list of upcoming games is reused before the pop-up fetches it again. */
    private static final Duration LIST_TTL = Duration.ofHours(3);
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
    final LiveTimeline timelinePart;   // (package: the tests read its line-ups)
    /** The scheduled refresh: what's due, the stats, the snapshots and the bet windows announced (LiveRefresher). */
    private final LiveRefresher refresher;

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
    final LiveCosts costs = new LiveCosts(this);   // Steward's part: live refreshes learnt, whole matches checked

    @Autowired(required = false)
    public void setSteward(Steward steward) {
        costs.steward = steward;
    }

    public LiveAnswers.MatchCost matchCost() {   // a whole match's cost and how many fit today (LiveCosts)
        return costs.matchCost();
    }

    boolean commentaryOn() { return settings == null || settings.liveCommentary(); }   // live refreshes read the commentary?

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
        this.refresher = new LiveRefresher(this, api, kept, fixturesPart, follows, comments, timelinePart, reserve, () -> events);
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
    public synchronized LiveAnswers.LiveState state() {
        Map<String, Object> usage = api.usage();
        List<LiveAnswers.LiveFixture> fixtures = new ArrayList<>();
        for (Map<String, Object> f : kept.fixtures.values()) {
            fixtures.add(fixture(f));
        }
        fixtures.sort(Comparator.comparing(f -> String.valueOf(f.kickoff())));
        return new LiveAnswers.LiveState(api.configured(), refreshMinutes(), maxGames, reserve,
                usage == null ? new LiveAnswers.CallsUsage(null, null, null, null)
                        : new LiveAnswers.CallsUsage(text(usage, "limit"), text(usage, "remaining"), text(usage, "reset"), text(usage, "checkedAt")),
                JsonMaps.text(lastRefresh), JsonMaps.text(kept.lastList), !refresher.active(Instant.now()).isEmpty(), kept.warning,
                new ArrayList<>(kept.tracked),
                kept.following.stream().map(fixturesPart::followed).flatMap(Optional::stream)
                        .map(w -> new LiveAnswers.Following((Long) w.get("gameId"), text(w, "eventId"), text(w, "tournament"),
                                text(w, "kickoff"), text(w, "home"), text(w, "away"))).toList(),
                fixtures, costs.matchCost());
    }

    /** A listed game as the pages read it, with whether stats are saved for it, its odds event and our game id. */
    private LiveAnswers.LiveFixture fixture(Map<String, Object> f) {
        String id = String.valueOf(f.get("id"));
        return new LiveAnswers.LiveFixture(id, text(f, "tournament"), text(f, "leagueId"), text(f, "date"),
                text(f, "kickoff"), text(f, "home"), text(f, "away"), text(f, "homeTeamGoalId"), text(f, "awayTeamGoalId"),
                text(f, "homeScore"), text(f, "awayScore"), text(f, "status"), JsonMaps.yes(f.get("live")),
                text(f, "minute"), text(f, "elapsed"), text(f, "extra"), text(f, "period"), text(f, "htHome"),
                text(f, "htAway"), text(f, "updatedAt"), kept.snapshots.containsKey(id), fixturesPart.eventId(id),
                games.game(GameRepository.GOAL, id).orElse(null));   // gameId: our game (the pages' id)
    }

    private static String text(Map<String, Object> m, String key) {
        return JsonMaps.text(m.get(key));
    }

    /** Reads a game's official events again (see refreshOfficial) and saves them; then the game as match() gives it. */
    public synchronized LiveAnswers.LiveMatch refreshEvents(String id) {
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
    public synchronized LiveAnswers.LiveMatch match(String id) {
        Map<String, Object> f = kept.fixtures.get(id);
        Map<String, Object> st = kept.stats.get(id);
        return new LiveAnswers.LiveMatch(f == null ? null : fixture(f), kept.tracked.contains(id),
                st == null ? null : new LiveAnswers.LiveStats(LiveRecords.rows(st.get("rows")), st.get("xg"), st.get("subs"),
                        LiveRecords.shooters(st.get("homePlayers")), LiveRecords.shooters(st.get("awayPlayers")), text(st, "updatedAt"), st.get("minute"),
                        st.get("final"), st.containsKey("stale") ? JsonMaps.yes(st.get("stale")) : null),
                refresher.snapshotList(id).stream().map(p -> new LiveAnswers.Snapshot(text(p, "period"), p.get("homeScore"),
                        p.get("awayScore"), p.get("xg"), LiveRecords.rows(p.get("rows")), text(p, "savedAt"))).toList(),
                kept.timeline.getOrDefault(id, List.of()).stream().map(e -> new LiveAnswers.TimelineEvent(text(e, "kind"),
                        text(e, "side"), text(e, "player"), text(e, "assist"), text(e, "info"), text(e, "score"), text(e, "minute"),
                        LiveRecords.whole(e, "half"), LiveRecords.whole(e, "elapsed"), e.get("order") == null ? null : JsonMaps.number(e.get("order")),
                        text(e, "source"), text(e, "at"), text(e, "clock"), LiveRecords.whole(e, "sec"))).toList(),
                JsonMaps.text(lastRefresh), refreshMinutes());
    }

    // ---------------------------------------------------------------- pop-up actions

    /** Today's games in our competitions: 1 call per competition, reused for 3 hours. */
    public synchronized LiveAnswers.LiveState loadFixtures(boolean force) {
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
    public LiveAnswers.LiveState track(List<String> ids) {
        boolean refreshNow;
        synchronized (this) {
            List<String> before = new ArrayList<>(kept.tracked);
            costs.checkFits(ids.stream().filter(id -> !before.contains(id) && kept.fixtures.containsKey(id)).count());
            kept.tracked.clear();
            for (String id : ids) {
                if (kept.fixtures.containsKey(id) && kept.tracked.size() < maxGames) {
                    kept.tracked.add(id);
                    if (!before.contains(id)) {
                        follows.pickedUp(id);
                    }
                }
            }
            refreshNow = !refresher.active(Instant.now()).isEmpty();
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
    public LiveAnswers.LiveState follow(String id) {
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
            refreshNow = now != null && refresher.active(Instant.now()).stream().anyMatch(f -> now.equals(String.valueOf(f.get("id"))));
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
    public synchronized LiveAnswers.LiveState unfollow(String id) {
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
    public synchronized LiveAnswers.LiveMatch replay(String eventId) {
        return replay(eventId, true, true);
    }

    /**
     * Post-Match: a finished game's stats (1 call: HT and FT come together), and if asked its goals, cards and subs
     * (3 calls: who scored, who was booked) and its commentary (1). A game Refresh Matches saved as finished needs no
     * look-up (its GOAL API id and scores are saved); otherwise its day's games are read first (1 call).
     */
    public synchronized LiveAnswers.LiveMatch replay(String eventId, boolean events, boolean withCommentary) {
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
        refresher.loadStats(id, kept.fixtures.get(id));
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
    public synchronized LiveAnswers.PostMatchDone postMatch(List<Map<String, Object>> list) {
        int loaded = 0, skipped = 0, calls = 0;
        List<String> missing = new ArrayList<>();
        Set<String> days = new LinkedHashSet<>();
        for (Map<String, Object> g : list) {
            String name = JsonMaps.text(g.get("home")) + " v " + JsonMaps.text(g.get("away"));
            Optional<Long> game = fixturesPart.gameByAny(JsonMaps.text(g.get("gameId") != null ? g.get("gameId") : g.get("eventId")));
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
                refresher.loadStats(id, kept.fixtures.get(id));
                loaded++;
            } catch (RuntimeException e) {
                log.warn("GOAL API stats for {} failed: {}", name, e.getMessage());
                missing.add(name);
            }
        }
        save();
        return new LiveAnswers.PostMatchDone(loaded, skipped, missing, calls);
    }

    // ---------------------------------------------------------------- the refresh

    @Scheduled(initialDelay = 15_000, fixedDelay = 10_000)   // checks often (free); calls GOAL API only when a refresh is due
    public synchronized void tick() {
        ApiCalls.job("Live refresh", refresher::refresh);   // traced under this name (the template's Tracing)
    }

    /** A refresh at kick-off, not at the next Data Refresh: LiveRefresher.kickOffDue. */
    boolean kickOffDue(List<Map<String, Object>> on, Instant now) {
        return refresher.kickOffDue(on, now);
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
    public synchronized LiveAnswers.Lineups lineups(long game) {
        return media.lineups(game);
    }

    /** Fetches a game's line-ups now, as asked (1 call, or 2 when its GOAL API id isn't known yet): GoalMedia. */
    public synchronized LiveAnswers.Lineups fetchLineups(long game) {
        return media.fetchLineups(game);
    }

    /** A finished game's highlights video as saved (no call): {url, title}, or {} if there's none. */
    public LiveAnswers.Highlights highlights(String id) {
        return media.highlights(id, false);
    }

    /** fetch: true asks GOAL API now (1 call, as asked on the match page), a finished game only: GoalMedia. */
    public LiveAnswers.Highlights highlights(String id, boolean fetch) {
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
    public synchronized LiveAnswers.Commentary commentary(String id) {
        return comments.card(id);
    }

    // ---------------------------------------------------------------- saved copy

    /** Clear Data (Settings): forget every game and its live data held here, then save that (nothing). */
    /** Writes what's held to the live tables (LiveState.save), with the last refresh's time. */
    void save() {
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
