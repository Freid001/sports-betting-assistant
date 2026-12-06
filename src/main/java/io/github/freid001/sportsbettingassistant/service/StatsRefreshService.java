package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.function.IntSupplier;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

import io.github.clockworkcastle.quartermaster.model.OfferAnswer;
import io.github.clockworkcastle.steward.Priority;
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

    @Autowired
    public StatsRefreshService(GoalStats goal, OddsCacheService odds, FootballRepository tables, Store store,
                               StatsProperties stats) {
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
                               boolean leagueScorers, Environment env) {
        this(goal, odds, tables, store,
                StatsProperties.from(env).withLeagueScorers(leagueScorers));
    }

    private int reserve = 50;   // GOAL API calls kept spare for live games (goal-api.reserve-calls)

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
        return store.refreshedAt("teams/" + code).map(t -> t.isBefore(GoalStats.seasonStart(LocalDate.now(UK))))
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

    /**
     * What a refresh would cost now, from what's saved (no calls): competitions (2 calls each), those with games in the
     * next 30 days (table, top scorers and 1 call per 100 results, so 3 or more each) and squads due (1 each). Before any matches are saved, which competitions have games
     * and which squads are due isn't known yet (gamesKnown false): stats counts all of them, squads 0.
     */
    public Estimate estimate() {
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
        long teamsCalls = mine.stream().filter(this::teamsDue).count();          // once a season
        long fixturesCalls = mine.stream().filter(this::fixturesDue).count();    // when more than 6 hours old
        // History (spec 001): last season's results and any missing ones, per league; spent only when ticked
        List<HistoryLeague> history = new ArrayList<>();
        long historyCalls = 0;
        for (String code : historyLeagues()) {
            long c = historyCalls(code);
            historyCalls += c;
            history.add(new HistoryLeague(code, Competitions.NAMES.getOrDefault(code, code), c, c == 0));
        }
        // the same refresh from fresh, as if nothing were saved (Settings' usage box: what each part costs, not what's
        // due now): every competition's teams and fixtures, results for every competition with games and its other
        // leagues, and a squad for every team playing in the next 2 weeks
        List<String> withAnyGames = known ? mine.stream().filter(playing::contains).toList() : mine;
        long freshResults = withAnyGames.stream().mapToLong(c -> 2 + resultPages(c)).sum()
                + neededLeagues(withAnyGames).stream().mapToLong(c -> (leagueScorers ? 2 : 1) + resultPages(c)).sum();
        int freshSquads = known ? squadsPlayingSoon().size() : squads;
        List<OfferAnswer.Part> fresh = List.of(new OfferAnswer.Part("teams", mine.size()),
                new OfferAnswer.Part("fixtures", mine.size()), new OfferAnswer.Part("results", freshResults),
                new OfferAnswer.Part("squads", freshSquads));
        // resultsMax, squadsMax: which numbers are the most it can be rather than a count: results before a season's
        // first download, squads while any are to be fetched (their missing top scorers aren't known until then)
        return new Estimate(mine.size(), teamsCalls, fixturesCalls, active, squads, players, known, statsCalls,
                !known || withGames.stream().anyMatch(c -> !seasonSaved(c)), !known || squads > 0, others.size(), otherCalls,
                history, historyCalls, reserve,
                List.of(new OfferAnswer.Part("teams", teamsCalls), new OfferAnswer.Part("fixtures", fixturesCalls),
                        new OfferAnswer.Part("results", statsCalls + otherCalls), new OfferAnswer.Part("squads", squads + players)), fresh);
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
                           @Schema(description = "What Steward prices (POST /api/allowances/offer): each part's action and how many calls it needs")
                           List<OfferAnswer.Part> parts,
                           @Schema(description = "The same parts from fresh, as if nothing were saved (what each part costs: Settings' usage box)")
                           List<OfferAnswer.Part> freshParts) {
        public Estimate {
            historyLeagues = historyLeagues == null ? List.of() : List.copyOf(historyLeagues);
            parts = parts == null ? List.of() : List.copyOf(parts);
            freshParts = freshParts == null ? parts : List.copyOf(freshParts);
        }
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
            // 2 weeks; fetched again once the team has played. 1 call per team (at most squadsLimit, soonest first).
            List<Long> squads = squadsToFetch(parts);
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
                    // optional work: it stops at 20% left (GoalApiAllowance), so it can't eat what live games need
                    long can = steward != null ? steward.available(GoalApiAllowance.NAME, Priority.OPTIONAL)
                            : goal.remaining() < 0 ? Long.MAX_VALUE : goal.remaining() - reserve;
                    if (cost > can) {
                        String why = "History stopped before " + code + ": " + cost + " GOAL API calls needed, "
                                + Math.max(0, can) + " left for optional work";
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
