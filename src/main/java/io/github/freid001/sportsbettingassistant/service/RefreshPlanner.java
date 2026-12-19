package io.github.freid001.sportsbettingassistant.service;

import java.util.stream.Collectors;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.Map;
import io.github.clockworkcastle.steward.Estimate.Part;
import io.github.clockworkcastle.steward.Calls;
import io.github.freid001.sportsbettingassistant.model.actions.History;
import io.github.clockworkcastle.steward.EndpointCall;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/**
 * What Refresh Matches would fetch, and what that costs, from what's saved: no calls. Steward says which calls are due
 * (its fetch log, @Stale, GameFinished); this lists them in the order a refresh makes them ({@link #plan}) and prices
 * them per part ({@link #estimate}). StatsRefreshService runs the plan.
 */
final class RefreshPlanner {

    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final StewardEndpoints endpoints;
    private final RefreshLists lists;
    private final FootballRepository tables;
    private final Store store;

    RefreshPlanner(StewardEndpoints endpoints, RefreshLists lists, FootballRepository tables, Store store) {
        this.endpoints = endpoints;
        this.lists = lists;
        this.tables = tables;
        this.store = store;
    }

    /** The leagues History covers: my competitions, and the leagues their clubs play in (if those are fetched). */
    List<String> historyLeagues() {
        return lists.historyLeagues();
    }

    /**
     * A league's History cost, from Steward's calls list for it (no calls): its due pages (this season's games so far
     * plus last season's, 100 a page, plus the page that reaches the season before), 0 once it's complete this season.
     */
    long historyCalls(String code) {
        carryOverHistory();
        return endpoints.calls(GoalEndpoints::history).forEach("league", List.of(code)).calls().stream()
                .filter(Calls.Entry::due).mapToLong(c -> c.cost() == null ? 1 : c.cost()).sum();
    }

    /**
     * History completed before it was a Steward endpoint (its refresh mark for this season): noted in Steward's fetch log
     * once, so it isn't fetched again.
     */
    private void carryOverHistory() {
        LocalDate today = LocalDate.now(UK);
        Set<Object> due = due(GoalEndpoints::history);
        for (String code : historyLeagues()) {
            if (due.contains(code)) {
                store.refreshedAt(GoalStats.historyName(code, today)).ifPresent(at -> endpoints.call(GoalEndpoints::history, code, 1).fetchedBefore(at));
            }
        }
    }

    /** My competitions GOAL API has (not only those with saved odds). */
    private List<String> mine() {
        return lists.competitions();
    }

    /** The values Steward says an endpoint's calls are due for now (its fetch log and @StaleAfter / @StaleOn). */
    private <P> Set<Object> due(StewardEndpoints.M2<GoalEndpoints, P, ?> m) {
        return endpoints.calls(m).due().stream().map(RefreshPlanner::firstValue).collect(Collectors.toSet());
    }

    /** A due call's first value: the league, or the team. */
    private static Object firstValue(EndpointCall c) {
        return c.args().values().values().iterator().next();
    }

    private Set<Object> due(StewardEndpoints.M3<GoalEndpoints, String, Integer, ?> m) {
        return endpoints.calls(m).due().stream().map(RefreshPlanner::firstValue).collect(Collectors.toSet());
    }

    /** The squads a run fetches: none if Squads isn't picked, else those due, at most squadsLimit (soonest first). */
    List<Long> squadsToFetch(StatsRefreshService.Parts parts) {
        List<Long> due = parts.squads() ? squadsDue() : List.of();
        return parts.squadsLimit() >= 0 && parts.squadsLimit() < due.size() ? due.subList(0, parts.squadsLimit()) : due;
    }

    /** Squads due, as Steward says (never fetched, or the team has played since: GameFinished), soonest game first. */
    List<Long> squadsDue() {
        Set<Object> due = due(GoalEndpoints::squad);
        return lists.teamsPlayingSoon().stream().filter(due::contains).toList();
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
    List<RefreshPlan.Call> plan(StatsRefreshService.Parts parts, Stage stage) {
        List<RefreshPlan.Call> calls = new ArrayList<>();
        List<String> mine = mine();
        if (stage != Stage.REST) {
            Set<Object> teams = due(GoalEndpoints::teams), fixtures = due(GoalEndpoints::fixtures);   // Steward's
            mine.forEach(c -> calls.add(RefreshPlan.competition(RefreshPlan.Kind.TEAMS, c, teams.contains(c), 1)));
            mine.forEach(c -> calls.add(RefreshPlan.competition(RefreshPlan.Kind.FIXTURES, c, fixtures.contains(c), 1)));
        }
        if (stage == Stage.FIRST) {
            return calls;
        }
        List<String> playing = tables.competitionsPlayingWithin(30);
        boolean known = !playing.isEmpty();
        // a refresh, after fetching the fixtures, goes by them (none: no results); an estimate before any are saved
        // counts every competition (better too high than low)
        List<String> withGames = known || stage == Stage.REST ? mine.stream().filter(playing::contains).toList() : mine;
        // which are due is Steward's (never fetched, or GameFinished since); unticked results: none
        Set<Object> results = parts.results() ? due(GoalEndpoints::results) : Set.of();
        Set<Object> table = parts.results() ? due(GoalEndpoints::table) : Set.of();
        Set<Object> scorers = parts.results() ? due(GoalEndpoints::scorers) : Set.of();
        for (String code : withGames) {
            competitionCalls(calls, code, results.contains(code), table.contains(code), scorers.contains(code), true, false);
        }
        for (String code : mine) {   // a scorer table read before its update time: read once more (GoalStaleness)
            if (!withGames.contains(code) && scorers.contains(code) && tables.scorersNeedReread(code)) {
                calls.add(RefreshPlan.competition(RefreshPlan.Kind.SCORERS, code, true, 1));
            }
        }
        for (String code : lists.otherLeagues(withGames)) {
            competitionCalls(calls, code, results.contains(code), table.contains(code), scorers.contains(code),
                    lists.leagueScorers(), true);
        }
        List<Long> due = squadsToFetch(parts);
        for (FootballRepository.TeamNext t : tables.nextGames(RefreshLists.SQUAD_DAYS)) {
            if (tables.goalId(t.id()).isPresent()) {
                calls.add(RefreshPlan.squad(t.id(), due.contains(t.id())));
            }
        }
        return calls;
    }

    /** A competition's results, table and (if wanted) top scorers. */
    private void competitionCalls(List<RefreshPlan.Call> calls, String code, boolean results, boolean table, boolean scorersDue,
                                  boolean scorers, boolean other) {
        calls.add(RefreshPlan.competition(RefreshPlan.Kind.RESULTS, code, results, resultPages(code)));
        calls.add(RefreshPlan.competition(RefreshPlan.Kind.TABLE, code, table, 1));
        if (scorers) {
            calls.add(RefreshPlan.competition(RefreshPlan.Kind.SCORERS, code, scorersDue, 1));
        }
    }

    /** Calls per part, of the due calls or of all of them (from fresh), in the parts' order. */
    private static List<Part> perPart(List<RefreshPlan.Call> calls, boolean dueOnly, long squadsUnknown) {
        Map<String, Long> n = new LinkedHashMap<>();
        for (String part : List.of("teams", "fixtures", "results", "squads")) {
            n.put(part, 0L);
        }
        calls.stream().filter(c -> !dueOnly || c.due()).forEach(c -> n.merge(c.part(), c.units(), Long::sum));
        if (squadsUnknown > 0) {
            n.put("squads", squadsUnknown);
        }
        return n.entrySet().stream().map(e -> new Part(e.getKey(), e.getValue())).toList();
    }

    /**
     * What a refresh would cost now, from what's saved (no calls): the plan's due calls per part (and all of them, as
     * Settings shows: freshParts). Before any matches are saved, which squads are due isn't known yet (gamesKnown
     * false): squads count every team in my competitions (better too high than low).
     */
    StatsRefreshService.RefreshEstimate estimate(int reserve) {
        List<String> mine = mine();
        List<RefreshPlan.Call> all = plan(StatsRefreshService.Parts.ALL, Stage.ALL);
        boolean known = !tables.competitionsPlayingWithin(30).isEmpty();
        long unknownSquads = known ? 0 : mine.stream().mapToInt(c -> Competitions.CLUBS.getOrDefault(c, 0)).sum();
        List<Part> parts = perPart(all, true, unknownSquads), fresh = perPart(all, false, unknownSquads);
        long count = all.stream().filter(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && !mine.contains(c.code())).count();
        long active = all.stream().filter(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && mine.contains(c.code())).count();
        long otherCalls = all.stream().filter(c -> c.due() && c.part().equals("results") && !mine.contains(c.code())).mapToLong(RefreshPlan.Call::units).sum();
        long resultsCalls = units(parts, "results");
        int squads = (int) units(parts, "squads");
        // History (spec 001): last season's results and any missing ones, per league; spent only when ticked
        List<StatsRefreshService.HistoryLeague> history = new ArrayList<>();
        long historyCalls = 0;
        for (String code : historyLeagues()) {
            long c = historyCalls(code);
            historyCalls += c;
            history.add(new StatsRefreshService.HistoryLeague(code, Competitions.NAMES.getOrDefault(code, code), c, c == 0));
        }
        // resultsMax, squadsMax: which numbers are the most it can be rather than a count: results before a season's
        // first download, squads while any are to be fetched
        boolean resultsMax = !known || all.stream().anyMatch(c -> c.due() && c.kind() == RefreshPlan.Kind.RESULTS && !seasonSaved(c.code()));
        return new StatsRefreshService.RefreshEstimate(mine.size(), units(parts, "teams"), units(parts, "fixtures"), active, squads, 0, known,
                resultsCalls - otherCalls, resultsMax, !known || squads > 0, (int) count, otherCalls,
                history, historyCalls, reserve, parts, fresh);
    }

    private static long units(List<Part> parts, String part) {
        return parts.stream().filter(p -> p.action().equals(part)).mapToLong(Part::units).sum();
    }
}
