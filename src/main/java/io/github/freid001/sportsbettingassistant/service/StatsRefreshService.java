package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import io.github.clockworkcastle.steward.Estimate.Part;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.freid001.sportsbettingassistant.model.actions.History;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * "Refresh Matches" on the Football page: fetches teams, season results, fixtures, league tables, top scorers and
 * squads from GOAL API (GoalStats) and saves them in the database tables (FootballTables). Runs in the
 * background; match pages then read the tables and make no calls (except head to head the first time).
 */
@Service
public class StatsRefreshService {

    static final int TOP_SCORERS = 20;                         // GOAL API's top scorers list: 20 a competition
    static final Duration GAME_LENGTH = Duration.ofHours(2);   // kick-off to full time, about (a game is over by then)
    static final Duration FIXTURES_KEEP = Duration.ofHours(6); // the next 30 days' fixtures: read again after 6 hours

    private final GoalStats goal;
    private final OddsCacheService odds;
    private final FootballRepository tables;
    private final Store store;

    private volatile Status status = new Status();
    private final StewardEndpoints endpoints;      // Steward's: GoalEndpoints' calls, which are due, fetching them
    private final RefreshLists lists;
    private final RefreshPlanner planner;   // what's due and what it costs (no calls)

    @Autowired
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               StewardEndpoints endpoints, RefreshLists lists) {
        this.endpoints = endpoints;
        this.lists = lists;
        this.planner = new RefreshPlanner(endpoints, lists, tables, store);
        this.goal = goal;
        this.odds = odds;
        this.tables = tables;
        this.store = store;
    }

    private int reserve = 50;   // GOAL API calls kept spare for live games (goal-api.reserve-calls)
    private GameEnds gameEnds;  // tells Steward which games finished since the last look (none in some tests)

    @Autowired(required = false)
    public void setGameEnds(GameEnds gameEnds) {
        this.gameEnds = gameEnds;
    }

    private void gamesEnded() {
        if (gameEnds != null) {
            gameEnds.check();
        }
    }

    /** Steward (the app's): history is optional work, stopped at its floor. Tests without one keep the reserve check. */
    private Steward steward;

    @Autowired(required = false)
    public void setSteward(Steward steward) {
        this.steward = steward;
    }

    @Autowired(required = false)
    public void setReserve(GoalApiProperties props) {
        this.reserve = props.reserveCalls();
    }


    /** The planner (tests). */
    RefreshPlanner planner() {
        return planner;
    }

    /** Fetches a league's history through Steward (its pages, saved and logged); the pages it read. */
    private int fetchHistory(String code) {
        endpoints.call(GoalEndpoints::history, code, 1).fetch();
        return goal.historyPagesRead(code);
    }

    // Refresh Matches runs on Spring's task executor; tests, a virtual thread
    private Executor tasks = Thread::startVirtualThread;

    @Autowired(required = false)
    public void setTasks(@Qualifier("applicationTaskExecutor") Executor tasks) {
        this.tasks = tasks;
    }

    /** Progress of the current or last refresh. */
    public static class Status {
        public boolean running;
        public int done;
        public int total;
        public String step = "";
        public String startedAt;
        public String finishedAt;
        public List<String> errors = new ArrayList<>();
    }

    public Status status() {
        Status s = status;
        if (s.finishedAt == null && !s.running) {
            s.finishedAt = lastRefresh().orElse(null);
        }
        return s;
    }

    /** When Refresh Matches last finished, if it has. */
    public Optional<String> lastRefresh() {
        return store.refreshedAt("stats").map(Instant::toString);
    }

    /** Starts a refresh in the background. Returns false if one is already running. */
    public synchronized boolean start() {
        return start(Parts.ALL);
    }

    /**
     * What a refresh fetches besides the matches (teams and fixtures, always): results (with tables and top
     * scorers) and squads. Untick one to save its calls. (players: top scorers looked up by name: no longer done.)
     * squadsLimit: at most this many squads, soonest games first (Steward's What Fits); -1: all that are due.
     */
    public record Parts(boolean results, boolean squads, boolean players, boolean history, int squadsLimit) {
        public static final Parts ALL = new Parts(true, true, true);

        /** The usual parts, without History (spec 001: it's only fetched when ticked). */
        public Parts(boolean results, boolean squads, boolean players) {
            this(results, squads, players, false);
        }

        /** Every squad that's due. */
        public Parts(boolean results, boolean squads, boolean players, boolean history) {
            this(results, squads, players, history, -1);
        }
    }

    /** Starts a refresh of these parts in the background. Returns false if one is already running. */
    public synchronized boolean start(Parts parts) {
        if (status.running) {
            return false;
        }
        Status s = new Status();
        s.running = true;
        s.startedAt = Instant.now().toString();
        s.step = "Starting";
        status = s;
        tasks.execute(() -> ApiCalls.job("Refresh Matches", () -> run(s, parts)));   // traced under this name
        return true;
    }

    /** Runs a refresh now, on this thread (tests). */
    Status runNow() {
        Status s = new Status();
        s.running = true;
        status = s;
        run(s, Parts.ALL);
        return s;
    }

    /** What a refresh would cost now, from what's saved (no calls): RefreshPlanner.estimate. */
    public RefreshEstimate estimate() {
        gamesEnded();
        return planner.estimate(reserve);
    }

    /** One league's History: last season's results and any missing ones (done: nothing left to fetch). */
    public record HistoryLeague(@Schema(example = "PL") String code, @Schema(example = "Premier League") String name,
                                @Schema(example = "4") long calls, boolean done) {
    }

    /** What Refresh Matches would cost now, in GOAL API calls, part by part (see estimate). */
    @Schema(description = "What Refresh Matches would cost now")
    public record RefreshEstimate(@Schema(example = "6") int competitions,
                           @Schema(description = "Teams lists due (once a season)") long teamsCalls,
                           @Schema(description = "Fixture lists due (over 6 hours old)") long fixturesCalls,
                           @Schema(description = "Competitions with games in the next 30 days") long active,
                           @Schema(description = "Squads due") int squads,
                           int players,
                           @Schema(description = "Fixtures are saved, so which competitions have games is known") boolean gamesKnown,
                           @Schema(description = "Tables, top scorers and results") long statsCalls,
                           @Schema(description = "statsCalls is the most it can be") boolean resultsMax,
                           @Schema(description = "squads is the most it can be") boolean squadsMax,
                           @Schema(description = "Other leagues the clubs play in") int otherLeagues,
                           long otherCalls,
                           List<HistoryLeague> historyLeagues,
                           @Schema(description = "History, if ticked") long historyCalls,
                           @Schema(description = "Calls kept spare for live games") int reserveCalls,
                           @Schema(description = "What Steward prices (POST /api/allowances/confirmation): each part's action and how many calls it needs")
                           List<Part> parts,
                           @Schema(description = "The same parts from fresh, as if nothing were saved (what each part costs: Settings' usage box)")
                           List<Part> freshParts) {
        public RefreshEstimate {
            historyLeagues = historyLeagues == null ? List.of() : List.copyOf(historyLeagues);
            parts = parts == null ? List.of() : List.copyOf(parts);
            freshParts = freshParts == null ? parts : List.copyOf(freshParts);
        }
    }

    private void run(Status s, Parts parts) {
        try {
            gamesEnded();
            // teams once a season, fixtures when more than 6 hours old; then, from the fixtures just saved, results,
            // tables and top scorers for competitions with games, and squads (call-breakdown: the plan's due calls)
            runCalls(s, planner.plan(parts, RefreshPlanner.Stage.FIRST));
            runCalls(s, planner.plan(parts, RefreshPlanner.Stage.REST));

            // History (spec 001), when ticked: each league not yet fetched, while the calls left (less the live
            // reserve) cover it; a league cut short keeps what it saved and is fetched again next time
            if (parts.history()) {
                for (String code : planner.historyLeagues()) {
                    long cost = planner.historyCalls(code);
                    if (cost == 0) {
                        continue;
                    }
                    // optional work: it stops at 20% left (GoalApiAllowance), so it can't eat what live games need
                    long can = steward != null ? steward.available(GoalApiAllowance.NAME, Priority.OPTIONAL)
                            : goal.remaining() < 0 ? Long.MAX_VALUE : goal.remaining() - reserve;
                    if (cost > can) {
                        String why = "History stopped before " + code + ": " + cost + " GOAL API calls needed, "
                                + Math.max(0, can) + " remaining for optional work";
                        s.errors.add(why);
                        break;
                    }
                    s.total++;   // (call() adds its other pages as they're made)
                    call(s, "History for " + Competitions.NAMES.getOrDefault(code, code),
                            () -> Steward.at(Priority.OPTIONAL, () -> fetchHistory(code)));
                }
            }

            Instant now = Instant.now();
            store.markRefreshed("stats", now);
            s.finishedAt = now.toString();
            s.step = "Done";
        } catch (Exception e) {
            s.errors.add(String.valueOf(e.getMessage()));
            s.step = "Stopped: " + e.getMessage();
        } finally {
            s.running = false;
        }
    }

    /**
     * Makes the due calls, part by part in order. With Steward, each part runs as its declared action (so Steward learns
     * what it really costs and says when that's far from declared) and each call at its part's priority.
     */
    private void runCalls(Status s, List<RefreshPlan.Call> calls) {
        List<RefreshPlan.Call> due = calls.stream().filter(RefreshPlan.Call::due).toList();
        s.total += due.size();   // (a season's results can take more pages: call() adds them as they come)
        Map<String, List<RefreshPlan.Call>> byPart = new LinkedHashMap<>();
        due.forEach(c -> byPart.computeIfAbsent(c.part(), k -> new ArrayList<>()).add(c));
        byPart.forEach((part, list) -> {
            Runnable work = () -> {
                int n = 0;
                for (RefreshPlan.Call c : list) {
                    String step = c.kind() == RefreshPlan.Kind.SQUAD ? "Squads (" + (++n) + " of " + list.size() + ")" : c.step();
                    call(s, step, () -> make(c));
                }
            };
            StewardAction action = steward == null || !"history".equals(part) ? null   // the rest are endpoints: Steward runs each call
                    : new History();
            if (action == null) {
                work.run();
                return;
            }
            long units = list.stream().mapToLong(RefreshPlan.Call::units).sum();
            try {
                steward.run(action.times(units), () -> { work.run(); return null; });
            } catch (Steward.Refused refused) {
                s.done += list.size();
                s.errors.add(part + ": " + refused.getMessage());
            }
        });
    }

    /** One planned call: the calls it made. */
    private int make(RefreshPlan.Call c) {
        return switch (c.kind()) {
            case TEAMS -> { endpoints.call(GoalEndpoints::teams, c.code()).fetch(); yield 1; }      // saved and logged by Steward
            case FIXTURES -> { endpoints.call(GoalEndpoints::fixtures, c.code()).fetch(); yield 1; }
            case RESULTS -> { endpoints.call(GoalEndpoints::results, c.code(), 1).fetch(); yield 1; }   // its pages
            case TABLE -> { endpoints.call(GoalEndpoints::table, c.code()).fetch(); yield 1; }
            case SCORERS -> { endpoints.call(GoalEndpoints::scorers, c.code()).fetch(); yield 1; }
            case SQUAD -> { endpoints.call(GoalEndpoints::squad, c.teamId()).fetch(); yield 1; }
        };
    }

    private void call(Status s, String step, IntSupplier work) {
        s.step = step;
        try {
            int calls = work.getAsInt();
            s.done += Math.max(1, calls);
            if (calls > 1) {
                s.total += calls - 1;   // a season's results took more than one page
            }
        } catch (RuntimeException e) {
            s.done++;
            s.errors.add(step + ": " + e.getMessage());
        }
    }
}
