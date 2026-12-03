package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.IntSupplier;

import org.springframework.stereotype.Service;

import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.localapp.repository.Store;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/**
 * "Refresh Matches" on the Football page: fetches teams, season results, fixtures, league tables, top scorers and
 * squads from GOAL API (GoalStats) and saves them in the database tables (FootballTables). Runs in the
 * background; match pages then read the tables and make no calls (except head to head the first time).
 */
@Service
public class StatsRefreshService {

    static final int SQUAD_DAYS = 14;                          // squads for teams playing within 2 weeks
    static final Duration SQUAD_KEEP = Duration.ofDays(3);
    static final int TOP_SCORERS = 20;                         // GOAL API's top scorers list: 20 a competition
    static final Duration GAME_LENGTH = Duration.ofHours(2);   // kick-off to full time, about (a game is over by then)
    static final Duration FIXTURES_KEEP = Duration.ofHours(6); // the next 30 days' fixtures: read again after 6 hours
    private static final java.time.ZoneId UK = java.time.ZoneId.of("Europe/London");     // ...fetched again after 3 days (goals so far)
    static final List<String> DEFAULT_LEAGUES = List.of("PL", "ELC", "BL1", "SA", "PD", "FL1", "DED", "PPL");

    private final GoalStats goal;
    private final OddsCacheService odds;
    private final FootballRepository tables;
    private final Store store;
    private final List<String> leagues;
    private final boolean leagueScorers;
    private final boolean otherLeagues;   // also the domestic leagues of the clubs (off: saves ~19 calls a refresh)

    private volatile Status status = new Status();

    @org.springframework.beans.factory.annotation.Autowired
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               io.github.freid001.sportsbettingassistant.config.StatsProperties stats) {
        this.goal = goal;
        this.odds = odds;
        this.tables = tables;
        this.store = store;
        this.leagueScorers = stats.leagueScorers();
        this.otherLeagues = stats.otherLeagues();
        this.leagues = stats.leagues() == null ? DEFAULT_LEAGUES : List.copyOf(stats.leagues());
    }

    /** Tests: stats from these settings, league-scorers as given. */
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               boolean leagueScorers, org.springframework.core.env.Environment env) {
        this(goal, odds, tables, store,
                io.github.freid001.sportsbettingassistant.config.StatsProperties.from(env).withLeagueScorers(leagueScorers));
    }

    private int reserve = 50;   // GOAL API calls kept spare for live games (goal-api.reserve-calls)

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setReserve(io.github.freid001.sportsbettingassistant.config.GoalApiProperties props) {
        this.reserve = props.reserveCalls();
    }

    private static final java.time.ZoneId UK = java.time.ZoneId.of("Europe/London");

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
        java.time.LocalDate today = java.time.LocalDate.now(UK);
        if (goal.historySaved(code, today)) {
            return 0;
        }
        long games = tables.finishedSince(code, GoalStats.seasonStart(today).toString()) + Competitions.seasonGames(code);
        return Math.min(GoalStats.HISTORY_PAGES, games / 100 + 1);
    }

    // Refresh Matches runs on Spring's task executor; tests, a virtual thread
    private java.util.concurrent.Executor tasks = Thread::startVirtualThread;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setTasks(@org.springframework.beans.factory.annotation.Qualifier("applicationTaskExecutor") java.util.concurrent.Executor tasks) {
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
     */
    public record Parts(boolean results, boolean squads, boolean players, boolean history) {
        public static final Parts ALL = new Parts(true, true, true);

        /** The usual parts, without History (spec 001: it's only fetched when ticked). */
        public Parts(boolean results, boolean squads, boolean players) {
            this(results, squads, players, false);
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
        tasks.execute(() -> io.github.freid001.localapp.debug.ApiCalls.job("Refresh Matches", () -> run(s, parts)));   // traced under this name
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
        List<String> mine = new ArrayList<>();
        for (String sport : odds.tournaments()) {
            String code = Competitions.CODES.get(OddsCacheService.footballName(sport));
            if (code != null && Competitions.GOAL_LEAGUES.containsKey(code) && !mine.contains(code)) {
                mine.add(code);
            }
        }
        return mine;
    }

    /** A competition's teams: once a season (they change between seasons, not during one), or if never fetched. */
    private boolean teamsDue(String code) {
        return store.refreshedAt("teams/" + code).map(t -> t.isBefore(GoalStats.seasonStart(java.time.LocalDate.now(UK))))
                .orElse(true);
    }

    /** A competition's fixtures: if more than 6 hours old (new games come into the 30 days, kick-offs move), or never. */
    private boolean fixturesDue(String code) {
        return store.refreshedAt("matches/" + code + "/SCHEDULED").map(t -> t.isBefore(Instant.now().minus(FIXTURES_KEEP)))
                .orElse(true);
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

    /** Squads due: teams playing in the next 2 weeks whose squad is missing or older than 3 days. */
    private List<Long> squadsDue() {
        Instant soon = Instant.now();
        return tables.teamsPlayingWithin(SQUAD_DAYS).stream()
                .filter(id -> tables.squadSavedAt(id).map(t -> t.isBefore(soon.minus(SQUAD_KEEP))).orElse(true))
                .filter(id -> tables.goalId(id).isPresent())
                .toList();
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
        java.time.ZoneId uk = java.time.ZoneId.of("Europe/London");
        java.time.LocalDate start = java.time.LocalDate.ofInstant(GoalStats.seasonStart(java.time.LocalDate.now(uk)), uk);
        return store.refreshedAt("results-full/" + code + "/" + start).isPresent();
    }

    private long resultPages(String code) {
        if (seasonSaved(code)) {
            return 1;
        }
        // the whole season the first time: how many pages isn't known until then, so the most it can be
        return GoalStats.MAX_PAGES;
    }

    /**
     * What a refresh would cost now, from what's saved (no calls): competitions (2 calls each), those with games in the
     * next 30 days (table, top scorers and 1 call per 100 results, so 3 or more each) and squads due (1 each). Before any matches are saved, which competitions have games
     * and which squads are due isn't known yet (gamesKnown false): stats counts all of them, squads 0.
     */
    public Map<String, Object> estimate() {
        List<String> mine = mine();
        List<String> playing = tables.competitionsPlayingWithin(30);
        boolean known = !playing.isEmpty();
        List<String> withGames = known ? mine.stream().filter(playing::contains).filter(this::resultsDue).toList() : mine;
        long active = withGames.size();
        // stats per competition: table + top scorers + its results, 100 a page (pages from the results saved so far)
        long statsCalls = withGames.stream().mapToLong(c -> 2 + resultPages(c)).sum();
        // the other leagues their clubs play in: results + table (+ top scorers)
        List<String> others = neededLeagues(withGames);
        long otherCalls = others.stream().mapToLong(c -> (leagueScorers ? 2 : 1) + resultPages(c)).sum();
        // before any fixtures are saved: every team in my competitions, national teams too (better too high than low)
        int squads = known ? squadsDue().size() : mine.stream().mapToInt(c -> Competitions.CLUBS.getOrDefault(c, 0)).sum();
        // top scorers missing from their club's squad aren't looked up any more (a scorer is matched to his squad entry
        // by GOAL API's player id; the few who aren't in it keep the scorer table's goals): no calls for them
        int players = 0;
        Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("competitions", mine.size());
        out.put("teamsCalls", mine.stream().filter(this::teamsDue).count());          // once a season
        out.put("fixturesCalls", mine.stream().filter(this::fixturesDue).count());    // when more than 6 hours old
        out.put("active", active);
        out.put("squads", squads);
        out.put("players", players);
        out.put("gamesKnown", known);
        out.put("statsCalls", statsCalls);
        // which numbers are the most it can be rather than a count: results before a season's first download, squads
        // while any are to be fetched (their missing top scorers aren't known until then)
        out.put("resultsMax", !known || withGames.stream().anyMatch(c -> !seasonSaved(c)));
        out.put("squadsMax", !known || squads > 0);
        out.put("otherLeagues", others.size());
        out.put("otherCalls", otherCalls);
        out.put("calls", mine.stream().filter(this::teamsDue).count() + mine.stream().filter(this::fixturesDue).count()
                + statsCalls + otherCalls + squads + players);
        // History (spec 001): last season's results and any missing ones, per league; spent only when ticked
        List<Map<String, Object>> history = new ArrayList<>();
        long historyCalls = 0;
        for (String code : historyLeagues()) {
            long c = historyCalls(code);
            historyCalls += c;
            Map<String, Object> h = new java.util.LinkedHashMap<>();
            h.put("code", code);
            h.put("name", Competitions.NAMES.getOrDefault(code, code));
            h.put("calls", c);
            h.put("done", c == 0);
            history.add(h);
        }
        out.put("historyLeagues", history);
        out.put("historyCalls", historyCalls);
        out.put("reserveCalls", reserve);
        return out;
    }

    private void run(Status s, Parts parts) {
        try {
            List<String> mine = mine();
            // teams once a season, fixtures when more than 6 hours old: otherwise what's saved is current
            List<String> teamsDue = mine.stream().filter(this::teamsDue).toList();
            List<String> fixturesDue = mine.stream().filter(this::fixturesDue).toList();
            s.total = teamsDue.size() + fixturesDue.size();
            for (String code : teamsDue) {
                call(s, "Teams in " + code, () -> { goal.saveTeams(code); return 1; });
            }
            for (String code : fixturesDue) {
                call(s, "Fixtures in " + code, () -> { goal.saveFixtures(code); return 1; });
            }
            // those with games in the next 30 days (from the saved fixtures, fetched now or within 6 hours)
            List<String> playing = tables.competitionsPlayingWithin(30);
            List<String> active = new ArrayList<>(mine.stream().filter(playing::contains).toList());
            if (!parts.results()) {
                active.clear();   // results, tables and top scorers unticked
            }
            active.removeIf(code -> !resultsDue(code));   // nothing finished since the last fetch: nothing new
            s.total += active.size() * 3;   // (results can take more than 1 call: the bar grows as they come)
            List<String> needed = neededLeagues(active);
            s.total += needed.size() * (leagueScorers ? 3 : 2);

            for (String code : active) {
                call(s, "Results in " + code, () -> goal.saveResults(code));
                call(s, "Table for " + code, () -> { goal.saveStandings(code); return 1; });
                call(s, "Top scorers in " + code, () -> { goal.saveScorers(code); return 1; });
            }
            // a scorer table read before its update time was kept (FootballTables.scorersNeedReread): read once more
            // (1 call each), so one GOAL API last updated last season is known
            for (String code : mine) {
                if (parts.results() && !active.contains(code) && tables.scorersNeedReread(code)) {
                    s.total++;
                    call(s, "Top scorers in " + code, () -> { goal.saveScorers(code); return 1; });
                }
            }
            for (String code : needed) {
                call(s, "Results in " + code, () -> goal.saveResults(code));
                call(s, "Table for " + code, () -> { goal.saveStandings(code); return 1; });
                if (leagueScorers) {
                    call(s, "Top scorers in " + code, () -> { goal.saveScorers(code); return 1; });
                }
            }

            // Squads (players, positions and each player's games and goals so far) of the teams playing in the next
            // 2 weeks; fetched again after 3 days so the goals stay current. 1 call per team.
            List<Long> squads = parts.squads() ? squadsDue() : List.of();
            s.total += squads.size();
            int n = 0;
            for (long id : squads) {
                String step = "Squads (" + (++n) + " of " + squads.size() + ")";
                call(s, step, () -> goal.saveSquad(id) ? 1 : 0);
            }

            // History (spec 001), when ticked: each league not yet fetched, while the calls left (less the live
            // reserve) cover it; a league cut short keeps what it saved and is fetched again next time
            if (parts.history()) {
                for (String code : historyLeagues()) {
                    long cost = historyCalls(code);
                    if (cost == 0) {
                        continue;
                    }
                    long left = goal.remaining();
                    if (left >= 0 && left - cost < reserve) {
                        String why = "History stopped before " + code + ": " + left + " GOAL API calls left, " + cost
                                + " needed, " + reserve + " kept spare for live games";
                        s.errors.add(why);
                        break;
                    }
                    s.total++;   // (call() adds its other pages as they're made)
                    call(s, "History for " + Competitions.NAMES.getOrDefault(code, code), () -> goal.saveHistory(code));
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

    /** One step (it returns the calls it made); errors are noted, not fatal. */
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
