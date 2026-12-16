package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import io.github.clockworkcastle.steward.Confirmation;
import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.Priority;
import io.github.freid001.sportsbettingassistant.config.BettingActions;
import io.github.clockworkcastle.steward.Endpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;
import io.github.freid001.sportsbettingassistant.config.StatsProperties;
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

    static final int SQUAD_DAYS = 14;                          // squads for teams playing within 2 weeks
    static final int TOP_SCORERS = 20;                         // GOAL API's top scorers list: 20 a competition
    static final Duration GAME_LENGTH = Duration.ofHours(2);   // kick-off to full time, about (a game is over by then)
    static final Duration FIXTURES_KEEP = Duration.ofHours(6); // the next 30 days' fixtures: read again after 6 hours
    private static final ZoneId UK = ZoneId.of("Europe/London");     // ...fetched again after 3 days (goals so far)
    static final List<String> DEFAULT_LEAGUES = List.of("PL", "ELC", "BL1", "SA", "PD", "FL1", "DED", "PPL");

    private final GoalStats goal;
    private final OddsCacheService odds;
    private final FootballRepository tables;
    private final Store store;
    private final List<String> leagues;
    private final boolean leagueScorers;
    private final boolean otherLeagues;   // also the domestic leagues of the clubs (off: saves ~19 calls a refresh)

    private volatile Status status = new Status();
    private final Endpoints endpoints;      // Steward's: GoalEndpoints' calls, which are due, fetching them
    /** The parts now made through GoalEndpoints (steward-endpoints moves the rest over, one at a time). */
    private static final Set<String> ENDPOINT_PARTS = Set.of("teams", "fixtures");
    private final RefreshLists lists;

    @Autowired
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               StatsProperties stats, Endpoints endpoints) {
        this.endpoints = endpoints;
        this.lists = new RefreshLists(odds);
        this.goal = goal;
        this.odds = odds;
        this.tables = tables;
        this.store = store;
        this.leagueScorers = stats.leagueScorers();
        this.otherLeagues = stats.otherLeagues();
        this.leagues = stats.leagues() == null ? DEFAULT_LEAGUES : List.copyOf(stats.leagues());
    }

    /** Tests: stats from these settings, league-scorers as given, and the endpoints GoalRefresh registers. */
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               boolean leagueScorers, Environment env, Endpoints endpoints) {
        this(goal, odds, tables, store,
                StatsProperties.from(env).withLeagueScorers(leagueScorers), endpoints);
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


    /** The leagues History covers: my competitions, and the leagues their clubs play in (if those are fetched). */
    private List<String> historyLeagues() {
        List<String> all = new ArrayList<>(mine());
        all.addAll(neededLeagues(mine()));
        return all;
    }

    /**
     * A league's History cost, from what's saved (no calls): this season's games so far plus last season's, 100 a call,
     * plus the call that reaches the season before. 0 once it's been fetched.
     */
    long historyCalls(String code) {
        LocalDate today = LocalDate.now(UK);
        if (goal.historySaved(code, today)) {
            return 0;
        }
        long games = tables.finishedSince(code, GoalStats.seasonStart(today).toString()) + Competitions.seasonGames(code);
        return Math.min(GoalStats.HISTORY_PAGES, games / 100 + 1);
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

    /**
     * Each of my competitions GOAL API has: its teams and the next 30 days' fixtures (2 calls; these are the Football
     * page's matches). Then for each with games coming up: results (1-3 calls), league table and top scorers (one
     * out of season costs just the 2).
     * Per domestic league its clubs play in (e.g. Bundesliga for Bayern in the Champions League): results,
     * table (+ top scorers). Then squads of teams playing in the next 2 weeks (1 call each, kept for 3 days).
     */
    /** My competitions GOAL API has (not only those with saved odds). */
    private List<String> mine() {
        return lists.competitions();
    }

    /** The values Steward says an endpoint's calls are due for now (its fetch log and @StaleAfter / @StaleOn). */
    private Set<Object> due(Endpoints.M2<GoalEndpoints, String, ?> m) {
        return endpoints.calls(m).dueArgs().stream().map(a -> a[0]).collect(java.util.stream.Collectors.toSet());
    }

    /** How long a played game without a result keeps its results due (GOAL API can take hours to publish one). */
    static final Duration RESULT_WAIT = Duration.ofDays(3);

    /**
     * Whether a competition's results (and table, top scorers) are worth fetching: never fetched, a game has
     * finished since they last were (kicked off at least 2 hours ago, after the last fetch less 2 hours), or a game
     * played in the last 3 days still has no result (GOAL API's results came without it: ask again).
     */
    private boolean resultsDue(String code) {
        Optional<Instant> last = store.refreshedAt("matches/" + code + "/FINISHED");
        if (last.isEmpty()) {
            return true;
        }
        Instant ended = Instant.now().minus(GAME_LENGTH);
        return tables.playedBetween(code, last.get().minus(GAME_LENGTH), ended)
                || tables.awaitingResult(code, Instant.now().minus(RESULT_WAIT), ended);
    }

    /** The squads a run fetches: none if Squads isn't picked, else those due, at most squadsLimit (soonest first). */
    List<Long> squadsToFetch(Parts parts) {
        List<Long> due = parts.squads() ? squadsDue() : List.of();
        return parts.squadsLimit() >= 0 && parts.squadsLimit() < due.size() ? due.subList(0, parts.squadsLimit()) : due;
    }

    /**
     * Squads due: teams playing in the next 2 weeks with no squad saved, or that have played since theirs was saved
     * (a player's season stats only change when his team plays). Soonest game first.
     */
    List<Long> squadsDue() {
        return squadsPlayingSoon().stream()
                .filter(id -> tables.squadSavedAt(id).map(saved -> tables.lastPlayed(id).map(saved::isBefore).orElse(false)).orElse(true))
                .toList();
    }

    /** Every team playing in the next 2 weeks that GOAL API knows, saved squad or not (a refresh from fresh). */
    List<Long> squadsPlayingSoon() {
        return tables.teamsPlayingWithin(SQUAD_DAYS).stream().filter(id -> tables.goalId(id).isPresent()).toList();
    }

    /** The domestic leagues the clubs of these competitions play in (e.g. Bundesliga for Bayern), not already in them. */
    private List<String> neededLeagues(List<String> active) {
        List<String> needed = new ArrayList<>();
        if (!otherLeagues) {
            return needed;   // a team's history is its games in my competitions only (e.g. Champions League games)
        }
        for (String code : active) {
            for (String country : tables.countries(code)) {
                String league = Competitions.COUNTRY_LEAGUES.get(country);
                if (league != null && leagues.contains(league) && !active.contains(league) && !needed.contains(league)) {
                    needed.add(league);
                }
            }
        }
        return needed;
    }

    /**
     * Results calls for a competition: 1 once its whole season is saved (the newest page reaches saved games and
     * stops); until then the whole season, counted from the games saved so far.
     */
    /** Whether a competition's whole season of results has been downloaded (since 1 July). */
    private boolean seasonSaved(String code) {
        ZoneId uk = ZoneId.of("Europe/London");
        LocalDate start = LocalDate.ofInstant(GoalStats.seasonStart(LocalDate.now(uk)), uk);
        return store.refreshedAt("results-full/" + code + "/" + start).isPresent();
    }

    private long resultPages(String code) {
        if (seasonSaved(code)) {
            return 1;
        }
        // the whole season the first time: how many pages isn't known until then, so the most it can be
        return GoalStats.MAX_PAGES;
    }

    /** Which calls a plan lists: teams lists and fixtures (made first), the rest (after them), or all. */
    enum Stage { FIRST, REST, ALL }

    /**
     * Refresh Matches' calls, in the order a refresh makes them, from what's saved (no calls; call-breakdown): each
     * competition's teams list and fixtures; for those with games in the next 30 days results, table and top scorers;
     * top scorer re-reads; the other leagues their clubs play in; then a squad per team playing in the next 2 weeks,
     * soonest first. Every call is listed (a refresh from fresh), each marked due if this refresh with these parts
     * makes it. Before any fixtures are saved, every competition counts as having games and no squads are listed.
     */
    List<RefreshPlan.Call> plan(Parts parts, Stage stage) {
        List<RefreshPlan.Call> calls = new ArrayList<>();
        List<String> mine = mine();
        if (stage != Stage.REST) {
            Set<Object> teams = due(GoalEndpoints::teams), fixtures = due(GoalEndpoints::fixtures);   // Steward's
            mine.forEach(c -> calls.add(RefreshPlan.competition(RefreshPlan.Kind.TEAMS, c, teams.contains(c), 1, true, false)));
            mine.forEach(c -> calls.add(RefreshPlan.competition(RefreshPlan.Kind.FIXTURES, c, fixtures.contains(c), 1, true, false)));
        }
        if (stage == Stage.FIRST) {
            return calls;
        }
        List<String> playing = tables.competitionsPlayingWithin(30);
        boolean known = !playing.isEmpty();
        // a refresh, after fetching the fixtures, goes by them (none: no results); an estimate before any are saved
        // counts every competition (better too high than low)
        List<String> withGames = known || stage == Stage.REST ? mine.stream().filter(playing::contains).toList() : mine;
        List<String> active = withGames.stream().filter(c -> parts.results() && resultsDue(c)).toList();
        for (String code : withGames) {
            competitionCalls(calls, code, active.contains(code), true, false);
        }
        for (String code : mine) {   // a scorer table read before its update time: read once more
            if (parts.results() && !active.contains(code) && tables.scorersNeedReread(code)) {
                calls.add(RefreshPlan.competition(RefreshPlan.Kind.SCORERS, code, true, 1, true, false));
            }
        }
        List<String> neededNow = neededLeagues(active);
        for (String code : neededLeagues(withGames)) {
            competitionCalls(calls, code, neededNow.contains(code), leagueScorers, true);
        }
        List<Long> due = squadsToFetch(parts);
        for (FootballRepository.TeamNext t : tables.nextGames(SQUAD_DAYS)) {
            if (tables.goalId(t.id()).isPresent()) {
                calls.add(RefreshPlan.squad(t.id(), t.name(), t.kickoff(), due.contains(t.id())));
            }
        }
        return calls;
    }

    /** A competition's results, table and (if wanted) top scorers. */
    private void competitionCalls(List<RefreshPlan.Call> calls, String code, boolean due, boolean scorers, boolean other) {
        boolean saved = seasonSaved(code);
        calls.add(RefreshPlan.competition(RefreshPlan.Kind.RESULTS, code, due, resultPages(code), saved, other));
        calls.add(RefreshPlan.competition(RefreshPlan.Kind.TABLE, code, due, 1, saved, other));
        if (scorers) {
            calls.add(RefreshPlan.competition(RefreshPlan.Kind.SCORERS, code, due, 1, saved, other));
        }
    }

    /** The plan's calls of one part (teams, fixtures, results, squads): Settings' breakdowns. */
    public List<Calls.Call> breakdown(String part) {
        // one item per call: a season's results not saved yet is up to 5 pages, each a call
        List<Calls.Call> out = new ArrayList<>();
        for (RefreshPlan.Call c : plan(Parts.ALL, Stage.ALL)) {
            if (!c.part().equals(part)) {
                continue;
            }
            for (long page = 1; page <= c.units(); page++) {
                String label = c.units() == 1 ? c.label() : c.label().replaceFirst("results, up to \\d+ pages",
                        "results, page " + page + " of up to " + c.units());
                out.add(new Calls.Call(label, c.why(), c.group(), c.due(), c.notDueBecause()));
            }
        }
        return out;
    }

    /** Calls per part, of the due calls or of all of them (from fresh), in the parts' order. */
    private static List<Confirmation.Part> perPart(List<RefreshPlan.Call> calls, boolean dueOnly, long squadsUnknown) {
        Map<String, Long> n = new LinkedHashMap<>();
        for (String part : List.of("teams", "fixtures", "results", "squads")) {
            n.put(part, 0L);
        }
        calls.stream().filter(c -> !dueOnly || c.due()).forEach(c -> n.merge(c.part(), c.units(), Long::sum));
        if (squadsUnknown > 0) {
            n.put("squads", squadsUnknown);
        }
        return n.entrySet().stream().map(e -> new Confirmation.Part(e.getKey(), e.getValue())).toList();
    }

    /**
     * What a refresh would cost now, from what's saved (no calls): the plan's due calls per part (and all of them, as
     * Settings shows: freshParts). Before any matches are saved, which squads are due isn't known yet (gamesKnown
     * false): squads count every team in my competitions (better too high than low).
     */
    public Estimate estimate() {
        gamesEnded();
        List<String> mine = mine();
        List<RefreshPlan.Call> all = plan(Parts.ALL, Stage.ALL);
        boolean known = !tables.competitionsPlayingWithin(30).isEmpty();
        long unknownSquads = known ? 0 : mine.stream().mapToInt(c -> Competitions.CLUBS.getOrDefault(c, 0)).sum();
        List<Confirmation.Part> parts = perPart(all, true, unknownSquads), fresh = perPart(all, false, unknownSquads);
        long count = all.stream().filter(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && !mine.contains(c.code())).count();
        long active = all.stream().filter(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && mine.contains(c.code())).count();
        long otherCalls = all.stream().filter(c -> c.due() && c.part().equals("results") && !mine.contains(c.code())).mapToLong(RefreshPlan.Call::units).sum();
        long resultsCalls = units(parts, "results");
        int squads = (int) units(parts, "squads");
        // History (spec 001): last season's results and any missing ones, per league; spent only when ticked
        List<HistoryLeague> history = new ArrayList<>();
        long historyCalls = 0;
        for (String code : historyLeagues()) {
            long c = historyCalls(code);
            historyCalls += c;
            history.add(new HistoryLeague(code, Competitions.NAMES.getOrDefault(code, code), c, c == 0));
        }
        // resultsMax, squadsMax: which numbers are the most it can be rather than a count: results before a season's
        // first download, squads while any are to be fetched
        boolean resultsMax = !known || all.stream().anyMatch(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && !seasonSaved(c.code()));
        return new Estimate(mine.size(), units(parts, "teams"), units(parts, "fixtures"), active, squads, 0, known,
                resultsCalls - otherCalls, resultsMax, !known || squads > 0, (int) count, otherCalls,
                history, historyCalls, reserve, parts, fresh);
    }

    private static long units(List<Confirmation.Part> parts, String part) {
        return parts.stream().filter(p -> p.action().equals(part)).mapToLong(Confirmation.Part::units).sum();
    }

    /** One league's History: last season's results and any missing ones (done: nothing left to fetch). */
    public record HistoryLeague(@Schema(example = "PL") String code, @Schema(example = "Premier League") String name,
                                @Schema(example = "4") long calls, boolean done) {
    }

    /** What Refresh Matches would cost now, in GOAL API calls, part by part (see estimate). */
    @Schema(description = "What Refresh Matches would cost now")
    public record Estimate(@Schema(example = "6") int competitions,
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
                           @Schema(description = "What Steward prices (POST /api/steward/confirmation): each part's action and how many calls it needs")
                           List<Confirmation.Part> parts,
                           @Schema(description = "The same parts from fresh, as if nothing were saved (what each part costs: Settings' usage box)")
                           List<Confirmation.Part> freshParts) {
        public Estimate {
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
            runCalls(s, plan(parts, Stage.FIRST));
            runCalls(s, plan(parts, Stage.REST));

            // History (spec 001), when ticked: each league not yet fetched, while the calls left (less the live
            // reserve) cover it; a league cut short keeps what it saved and is fetched again next time
            if (parts.history()) {
                for (String code : historyLeagues()) {
                    long cost = historyCalls(code);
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
                            () -> Steward.at(Priority.OPTIONAL, () -> goal.saveHistory(code)));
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
            Action action = steward == null || ENDPOINT_PARTS.contains(part) ? null   // endpoints: Steward runs and learns each call
                    : BettingActions.DECLARED.stream().filter(a -> a.name().equals(part)).findFirst().orElse(null);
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
            case TEAMS -> { endpoints.calls(GoalEndpoints::teams).fetch(new Object[] {c.code()}); yield 1; }      // saved and logged by Steward
            case FIXTURES -> { endpoints.calls(GoalEndpoints::fixtures).fetch(new Object[] {c.code()}); yield 1; }
            case RESULTS -> goal.saveResults(c.code());
            case TABLE -> { goal.saveStandings(c.code()); yield 1; }
            case SCORERS -> { goal.saveScorers(c.code()); yield 1; }
            case SQUAD -> goal.saveSquad(c.teamId()) ? 1 : 0;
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
