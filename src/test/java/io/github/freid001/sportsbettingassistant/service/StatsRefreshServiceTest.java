package io.github.freid001.sportsbettingassistant.service;

import static io.github.freid001.sportsbettingassistant.support.Records.asMap;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.json.BasicJsonParser;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStatsTest;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.StatsJson;

/** Refresh Matches (which GOAL API calls it makes), league tables worked out from results, and a team's results. */
class StatsRefreshServiceTest {

    static final String PL = "/leagues/" + Competitions.GOAL_LEAGUES.get("PL");
    static final String BL1 = "/leagues/" + Competitions.GOAL_LEAGUES.get("BL1");
    static final String PD = "/leagues/" + Competitions.GOAL_LEAGUES.get("PD");
    static final String EMPTY = "{\"data\":[]}";

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    FootballRepository tables;
    OddsCacheService odds;
    StatsRefreshService stats;
    GoalApiClient client;   // the service's GOAL API client, guarded by Steward (its calls-left count)
    Steward steward;
    MemoryAllowanceStore runs;   // Steward's store: what each run spent
    io.github.clockworkcastle.steward.StewardEndpoints endpoints;   // Refresh Matches' GoalEndpoints, as Steward has them
    io.github.freid001.sportsbettingassistant.service.RefreshLists lists;
    final io.github.freid001.sportsbettingassistant.support.MovingClock clock = new io.github.freid001.sportsbettingassistant.support.MovingClock(Instant.now());   // Steward's: how old its fetches are

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        odds = OddsCache.of(api, store, new MockEnvironment().withProperty("football.tournaments[0]", "epl"));
        stats = service(true);
    }

    private StatsRefreshService service(boolean leagueScorers) {
        MockEnvironment env = new MockEnvironment().withProperty("football.tournaments[0]", "epl")
                .withProperty("stats.other-leagues", "true");   // most tests here check the other leagues' calls
        steward = new Steward(List.of(new GoalApiAllowance()), runs = new MemoryAllowanceStore(), clock);
        client = new GoalApiClient("k", api.url(), steward);
        GoalStats goal = new GoalStats(client, tables, store);
        lists = GoalRefresh.lists(odds, tables, env, leagueScorers);
        endpoints = GoalRefresh.endpoints(steward, client, goal, lists, tables, store);
        StatsRefreshService service = new StatsRefreshService(goal, odds, tables, store, endpoints, lists);
        service.setGameEnds(new GameEnds(steward, tables, store, lists, clock));   // as Spring wires it
        return service;
    }

    /** What a Settings row's pop-up lists: Steward's calls of that part. */
    private List<io.github.clockworkcastle.steward.Calls.Entry> breakdown(String part) {
        return io.github.freid001.sportsbettingassistant.config.RefreshBreakdowns.of(part, endpoints).calls();
    }

    private void waitUntilDone(StatsRefreshService s) throws InterruptedException {
        long end = System.currentTimeMillis() + 10_000;
        while (s.status().running && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    private static int nextId = 1000;

    /** A finished match in the tables' shape. */
    private static String match(long home, long away, Integer hg, Integer ag, String stage, String date) {
        String score = hg == null ? "{\"home\":null,\"away\":null}" : "{\"home\":" + hg + ",\"away\":" + ag + "}";
        return "{\"id\":" + (nextId++) + ",\"status\":\"FINISHED\",\"utcDate\":\"" + date + "\",\"stage\":\"" + stage + "\","
                + "\"homeTeam\":{\"id\":" + home + ",\"name\":\"T" + home + "\",\"shortName\":\"T" + home + "\"},"
                + "\"awayTeam\":{\"id\":" + away + ",\"name\":\"T" + away + "\",\"shortName\":\"T" + away + "\"},"
                + "\"score\":{\"fullTime\":" + score + "}}";
    }

    private boolean plFixtures;

    /** GOAL API lists a Premier League game in the next 30 days, so Refresh Matches treats it as active. */
    private void premierLeagueHasFixtures() {
        plFixtures = true;
    }

    /** One upcoming game in GOAL API's fixtures shape. */
    private static final String ONE_FIXTURE = "{\"data\":[{\"id\":\"f1\",\"apiId\":\"9001\",\"kickoffUtc\":\""
            + Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.SECONDS)
            + "\",\"homeTeamId\":\"g1\",\"awayTeamId\":\"g2\",\"homeTeamName\":\"Club 1\",\"awayTeamName\":\"Club 2\","
            + "\"teamHomeBadge\":\"https://b/1_club.jpg\",\"teamAwayBadge\":\"https://b/2_club.jpg\",\"matchStatus\":\"Not Started\"}]}";

    /** GOAL API's team list: team i is "g{i}", id i, from the given country. */
    private static String goalTeams(String... countries) {
        StringBuilder b = new StringBuilder("{\"data\":[");
        for (int i = 0; i < countries.length; i++) {
            b.append(i > 0 ? "," : "").append("{\"id\":\"g").append(i + 1).append("\",\"apiId\":\"").append(i + 1)
                    .append("\",\"name\":\"Club ").append(i + 1).append("\",\"badge\":\"https://b/").append(i + 1)
                    .append("_club.jpg\",\"country\":\"").append(countries[i]).append("\"}");
        }
        return b.append("]}").toString();
    }

    /** Every Premier League call answered (teams as given, the rest empty). */
    private void premierLeagueAnswers(String teams) {
        api.answer(PL + "/teams", 200, teams);
        api.answer(PL + "/results", 200, EMPTY);
        api.answer(PL + "/fixtures", 200, plFixtures ? ONE_FIXTURE : EMPTY);
        api.answer(PL + "/standings", 200, EMPTY);
        api.answer(PL + "/top-scorers", 200, EMPTY);
    }

    private void savedResults() {
        tables.saveMatches("PL", "FINISHED", "{\"competition\":{\"name\":\"Premier League\",\"type\":\"LEAGUE\"},\"matches\":["
                + match(1, 2, 2, 0, "REGULAR_SEASON", "2026-08-16T14:00:00Z") + ","
                + match(2, 3, 1, 1, "REGULAR_SEASON", "2026-08-23T14:00:00Z") + ","
                + match(3, 1, 3, 1, "REGULAR_SEASON", "2026-08-30T14:00:00Z") + ","
                + match(1, 3, 5, 0, "QUARTER_FINALS", "2026-09-06T14:00:00Z") + ","   // knockout: not in the table
                + match(2, 1, null, null, "REGULAR_SEASON", "2026-09-13T14:00:00Z") + "]}");   // no score yet
    }

    @Test
    @SuppressWarnings("unchecked")
    void leagueTableIsWorkedOutFromResults() throws Exception {
        savedResults();
        Map<String, Object> out = new BasicJsonParser().parseMap(StatsJson.standingsJson(tables, "PL").orElseThrow());
        Map<String, Object> total = (Map<String, Object>) ((List<Object>) out.get("standings")).get(0);
        List<Map<String, Object>> table = (List<Map<String, Object>>) total.get("table");

        assertThat(table).extracting(r -> ((Map<String, Object>) r.get("team")).get("name")).containsExactly("T3", "T1", "T2");
        assertThat(table.get(0)).containsEntry("points", 4L).containsEntry("won", 1L).containsEntry("draw", 1L)
                .containsEntry("goalsFor", 4L).containsEntry("goalDifference", 2L).containsEntry("position", 1L);
        assertThat(table.get(2)).containsEntry("lost", 1L).containsEntry("playedGames", 2L);
        assertThat(((Map<String, Object>) out.get("competition")).get("name")).isEqualTo("Premier League");
    }

    @Test
    void noSavedResultsMeansNoTable() {
        assertThat(StatsJson.standingsJson(tables, "BL1")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void aTeamsResultsComeNewestFirst() throws Exception {
        savedResults();
        String json = StatsJson.teamResults(tables, 1).orElseThrow();
        List<Map<String, Object>> matches = (List<Map<String, Object>>) new BasicJsonParser().parseMap(json).get("matches");
        assertThat(matches).extracting(m -> m.get("utcDate"))
                .containsExactly("2026-09-13T14:00:00Z", "2026-09-06T14:00:00Z", "2026-08-30T14:00:00Z", "2026-08-16T14:00:00Z");
        assertThat(StatsJson.teamResults(tables, 99)).isEmpty();
    }

    @Test
    void refreshFetchesTournamentAndNeededLeagueDataThenRecordsWhen() throws Exception {
        // Premier League has fixtures; one of its teams is German, so the Bundesliga is needed too
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "Germany", "Narnia"));
        api.answer(BL1 + "/results", 200, EMPTY);
        api.answer(BL1 + "/standings", 200, EMPTY);
        api.answer(BL1 + "/top-scorers", 403, "{\"message\":\"paid\"}");

        assertThat(stats.status().finishedAt).isNull();
        assertThat(stats.start()).isTrue();
        waitUntilDone(stats);

        StatsRefreshService.Status s = stats.status();
        assertThat(s.running).isFalse();
        // PL: teams, fixtures, results, table, scorers; BL1: results, table, scorers; the 2 teams' squads (playing soon)
        assertThat(s.total).isEqualTo(10);
        assertThat(s.done).isEqualTo(10);
        assertThat(s.step).isEqualTo("Done");
        assertThat(s.errors).anyMatch(e -> e.startsWith("Top scorers in BL1: ") && e.contains("403"));   // (the squads: no answer here)
        assertThat(api.count(PL + "/results")).isEqualTo(1);
        assertThat(stats.lastRefresh()).isPresent();
        assertThat(store.refreshedAt("stats")).isPresent();
    }

    @Test
    void refreshMatchesRunsOnTheTaskExecutorItsGiven() throws Exception {
        // the app: Spring's task executor (applicationTaskExecutor); here one that runs it at once and counts
        premierLeagueAnswers(EMPTY);
        AtomicInteger ran = new AtomicInteger();
        stats.setTasks(r -> { ran.incrementAndGet(); r.run(); });
        assertThat(stats.start()).isTrue();
        assertThat(ran.get()).isEqualTo(1);
        assertThat(stats.status().running).as("done by the time start returns: it ran on the executor given").isFalse();
    }

    @Test
    void aCompetitionWithNoGamesComingUpCostsJustItsTeamsAndFixtures() throws Exception {
        premierLeagueAnswers(EMPTY);   // GOAL API lists no game in the next 30 days (out of season)
        assertThat(stats.start()).isTrue();
        waitUntilDone(stats);
        assertThat(stats.status().total).isEqualTo(2);
        assertThat(api.count(PL + "/teams")).isEqualTo(1);
        assertThat(api.count(PL + "/fixtures")).isEqualTo(1);
        assertThat(api.count(PL + "/results")).isZero();
        assertThat(api.count(PL + "/standings")).isZero();
    }

    @Test
    void theEstimateCountsCompetitionsThenTheOnesWithGamesOnceMatchesAreSaved() throws Exception {
        // nothing saved yet (after Clear Data): which have games isn't known, so stats counts every competition
        assertThat(asMap(stats.estimate())).containsEntry("competitions", 1).containsEntry("active", 1L)
                .containsEntry("squads", 20).containsEntry("players", 0).containsEntry("gamesKnown", false)
                .containsEntry("statsCalls", 7L).containsEntry("resultsMax", true).containsEntry("squadsMax", true);   // the most: 5 pages of results, 20 clubs (no top scorers looked up)   // squads: the 20 clubs, guessed
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start();
        waitUntilDone(stats);
        Map<String, Object> e = asMap(stats.estimate());
        // its results were just fetched and nothing has finished since: none needed
        assertThat(e).containsEntry("competitions", 1).containsEntry("active", 0L).containsEntry("gamesKnown", true);
        assertThat(api.count(PL + "/teams")).as("estimating makes no calls").isEqualTo(1);
    }

    @Test
    void aGameFinishedTodayShowsItsScoreOnTheFootballPage() {
        String kickoff = Instant.now().minus(Duration.ofHours(3)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "FINISHED", "{\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\"},\"matches\":[{\"id\":7001,"
                + "\"utcDate\":\"" + kickoff + "\",\"status\":\"FINISHED\",\"homeTeam\":{\"id\":1,\"name\":\"Arsenal\"},"
                + "\"awayTeam\":{\"id\":2,\"name\":\"Chelsea\"},\"score\":{\"fullTime\":{\"home\":2,\"away\":1},"
                + "\"halfTime\":{\"home\":1,\"away\":0}}}]}");
        String later = Instant.now().plus(Duration.ofHours(20)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "SCHEDULED", "{\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\"},\"matches\":[{\"id\":7002,"
                + "\"utcDate\":\"" + later + "\",\"status\":\"TIMED\",\"homeTeam\":{\"id\":2,\"name\":\"Chelsea\"},"
                + "\"awayTeam\":{\"id\":1,\"name\":\"Arsenal\"}}]}");
        var list = odds.readGames("soccer_epl", 30).orElseThrow().events();
        assertThat(list).extracting(e -> e.result()).as("only the finished game has a score").containsExactly("2–1", null);
    }

    @Test
    void afterARefreshTheEstimateIsTheNormalRefresh() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        Map<String, Object> e = asMap(stats.estimate());
        // nothing: teams once a season, fixtures fetched under 6 hours ago, no game finished since the results, squads
        // just fetched
        assertThat(e).containsEntry("gamesKnown", true).containsEntry("teamsCalls", 0L).containsEntry("fixturesCalls", 0L)
                .containsEntry("statsCalls", 0L).containsEntry("squads", 0).containsEntry("players", 0);

        // a game that finished since the last fetch (yesterday's): its results are due again
        String played = Instant.now().minus(Duration.ofHours(5)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "FINISHED", "{\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\"},\"matches\":[{\"id\":7100,"
                + "\"utcDate\":\"" + played + "\",\"status\":\"FINISHED\",\"homeTeam\":{\"id\":1,\"name\":\"A\"},"
                + "\"awayTeam\":{\"id\":2,\"name\":\"B\"},\"score\":{\"fullTime\":{\"home\":1,\"away\":0}}}]}");
        store.markRefreshed("game-ends", Instant.now().minus(Duration.ofDays(1)));   // GameEnds last looked yesterday
        clock.now = clock.now.plusSeconds(60);
        assertThat(asMap(stats.estimate())).containsEntry("statsCalls", 3L);
    }

    @Test
    void aRefreshSoonAfterTheLastSkipsResultsWhenNothingHasFinished() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        assertThat(api.count(PL + "/results")).isEqualTo(1);
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start();   // straight after: no game has finished
        waitUntilDone(stats);
        assertThat(api.count(PL + "/results")).as("not again").isEqualTo(1);
        assertThat(api.count(PL + "/standings")).isEqualTo(1);
        assertThat(api.count(PL + "/top-scorers")).isEqualTo(1);
        assertThat(api.count(PL + "/fixtures")).as("fixtures fetched under 6 hours ago: not again").isEqualTo(1);
        assertThat(api.count(PL + "/teams")).as("teams: once a season").isEqualTo(1);
    }

    @Test
    void aGamePlayedButStillWithoutAResultKeepsItsResultsDue() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        assertThat(api.count(PL + "/results")).isEqualTo(1);
        // a game kicked off 3 hours ago, but GOAL API's results came without it (it publishes them late); the
        // competition still has its game in 3 days
        Db.update(store, "INSERT INTO games (competition, kickoff_at, home_team_id, away_team_id, status) SELECT competition, ?, "
                        + "away_team_id, home_team_id, 'SCHEDULED' FROM games WHERE competition = 'PL' LIMIT 1",
                Instant.now().minus(Duration.ofHours(3)).toString());
        clock.now = clock.now.plusSeconds(60);
        assertThat(asMap(stats.estimate())).as("its results are still due").containsEntry("statsCalls", 3L);
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start();
        waitUntilDone(stats);
        assertThat(api.count(PL + "/results")).as("asked again").isEqualTo(2);
        // played 4 days ago and still nothing (e.g. abandoned): given up on
        Db.update(store, "UPDATE games SET kickoff_at = ? WHERE id = (SELECT MAX(id) FROM games WHERE competition = 'PL')",
                Instant.now().minus(Duration.ofDays(4)).toString());
        assertThat(asMap(stats.estimate())).containsEntry("statsCalls", 0L);
    }

    @Test
    void theEstimateIsThePlanAndARefreshMakesExactlyItsCallsEachPartAsItsStewardAction() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        // a new season's teams list and fixtures 7 hours old: those 2 are due, the rest is saved and current
        clock.now = clock.now.plus(Duration.ofHours(7));
        steward.publish(new NewSeason());
        var est = stats.estimate();
        assertThat(est.parts()).extracting(p -> p.action() + " " + p.units())
                .containsExactly("teams 1", "fixtures 1", "results 0", "squads 0");
        // Settings prices it from fresh: everything listed, due or not
        assertThat(est.freshParts()).extracting(p -> p.action() + " " + p.units())
                .contains("teams 1", "fixtures 1", "squads 2");
        int before = api.total();
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.setSteward(steward);
        stats.start();
        waitUntilDone(stats);
        assertThat(api.total() - before).as("the calls the estimate listed, no more").isEqualTo(2);
        // each call ran as its endpoint, so Steward knows what it really cost (and says if that's far off)
        assertThat(runs.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.teams", "", 10)).containsExactly(1L, 1L);
        assertThat(runs.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.fixtures", "", 10)).containsExactly(1L, 1L);
        // the breakdowns are in plain words: no GOAL API paths
        for (String part : List.of("teams", "fixtures", "results", "squads")) {
            assertThat(breakdown(part)).allSatisfy(c -> assertThat(c.label()).doesNotContain("/"));
        }
        assertThat(breakdown("results")).extracting(c -> c.label())
                .contains("Premier League · table", "Premier League · top scorers").anyMatch(l -> l.startsWith("Premier League · results"));
        assertThat(breakdown("fixtures").get(0).notDueBecause()).isEqualTo("saved under 6 hours ago");
        assertThat(breakdown("results").get(0).notDueBecause()).isEqualTo("no game finished since the last refresh");
    }

    /** js-tidy: Steward's calls lists (what the pages price now) count what the app's estimate counts, due and from fresh. */
    private void stewardsListsMatchTheEstimate() {
        var est = stats.estimate();
        for (var p : est.parts()) {
            assertThat(breakdown(p.action()).stream().filter(c -> c.due()).count()).as(p.action() + " due").isEqualTo(p.units());
        }
        for (var p : est.freshParts()) {
            assertThat((long) breakdown(p.action()).size()).as(p.action() + " from fresh").isEqualTo(p.units());
        }
    }

    @Test
    void stewardsListsCountWhatTheEstimateCounts() throws Exception {
        // nothing saved: squads up to every club in my competitions (the fixtures not known yet)
        stewardsListsMatchTheEstimate();
        assertThat(breakdown("squads")).isNotEmpty().allSatisfy(c -> assertThat(c.label()).contains("up to"));
        // a season not saved yet: results up to 5 pages
        premierLeagueHasFixtures();
        stewardsListsMatchTheEstimate();
        // after a refresh, and 7 hours on (fixtures due, the rest saved)
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        stewardsListsMatchTheEstimate();
        clock.now = clock.now.plus(Duration.ofHours(7));
        stewardsListsMatchTheEstimate();
    }

    @Test
    void aSeasonNotSavedYetIsUpToFivePagesOfResults() {
        // fixtures saved (games in the next 30 days), no results yet: results up to 5 pages, table and top scorers
        long now = Instant.now().getEpochSecond();
        Db.update(store, "INSERT INTO teams (id, name) VALUES (1, 'Club 1'), (2, 'Club 2')");
        Db.update(store, "INSERT INTO games (competition, kickoff_at, home_team_id, away_team_id, status) VALUES ('PL', ?, 1, 2, 'SCHEDULED')",
                Instant.ofEpochSecond(now).plus(Duration.ofDays(3)).toString());
        assertThat(breakdown("results")).extracting(c -> c.label() + " / " + c.group())
                .containsExactly("Premier League · results page 1 / Premier League", "Premier League · results page 2 / Premier League",
                        "Premier League · results page 3 / Premier League", "Premier League · results page 4 / Premier League",
                        "Premier League · results page 5 / Premier League", "Premier League · table / Premier League",
                        "Premier League · top scorers / Premier League");
        assertThat(stats.estimate().parts()).extracting(p -> p.action() + " " + p.units()).contains("results 7");
    }

    @Test
    void teamsOnceASeasonAndFixturesAfterSixHours() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        stats.start();
        waitUntilDone(stats);
        // 7 hours on: the fixtures are due again, the teams aren't (same season)
        clock.now = clock.now.plus(Duration.ofHours(7));
        assertThat(asMap(stats.estimate())).containsEntry("teamsCalls", 0L).containsEntry("fixturesCalls", 1L);
        // Settings' usage box prices the parts from fresh: the teams list still costs its 1 call there
        assertThat(stats.estimate().freshParts()).extracting(p -> p.action() + " " + p.units())
                .contains("teams 1", "fixtures 1");
        assertThat(stats.estimate().parts()).extracting(p -> p.action() + " " + p.units()).contains("teams 0");
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start();
        waitUntilDone(stats);
        assertThat(api.count(PL + "/fixtures")).isEqualTo(2);
        assertThat(api.count(PL + "/teams")).isEqualTo(1);
        // a new season: the teams list is due again
        clock.now = clock.now.plusSeconds(60);
        steward.publish(new NewSeason());
        assertThat(asMap(stats.estimate())).containsEntry("teamsCalls", 1L);
    }

    @Test
    void untickedPartsCostNothing() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start(new StatsRefreshService.Parts(false, false));   // the matches only
        waitUntilDone(stats);
        assertThat(stats.status().total).isEqualTo(2);
        assertThat(api.count(PL + "/teams")).isEqualTo(1);
        assertThat(api.count(PL + "/fixtures")).isEqualTo(1);
        assertThat(api.count(PL + "/results")).isZero();
        assertThat(api.count(PL + "/standings")).isZero();
        assertThat(api.count(PL + "/top-scorers")).isZero();
        assertThat(api.count("/teams/g1/players")).as("no squads").isZero();
        assertThat(odds.hasGames("soccer_epl")).as("the matches are still saved").isTrue();
    }

    @Test
    void topScorersMissingFromTheirSquadsArentLookedUpNoCallsForThem() throws Exception {
        premierLeagueHasFixtures();
        api.answer(PL + "/top-scorers", 200, "{\"data\":[{\"playerKey\":\"1\",\"playerName\":\"Striker One\",\"teamName\":\"Club 1\",\"goals\":\"9\"}]}");
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start(StatsRefreshService.Parts.ALL);
        waitUntilDone(stats);
        assertThat(asMap(stats.estimate())).containsEntry("players", 0);
        assertThat(api.count("/players/search")).as("no look-ups by name").isZero();
    }

    @Test
    void resultsWithoutSquads() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start(new StatsRefreshService.Parts(true, false));
        waitUntilDone(stats);
        assertThat(api.count(PL + "/results")).isEqualTo(1);
        assertThat(api.count("/teams/g1/players")).isZero();
        assertThat(api.count("/teams/g2/players")).isZero();
    }

    @Test
    void theFootballPagesMatchesComeFromRefreshStatsWithoutAnyOddsSaved() throws Exception {
        premierLeagueHasFixtures();                       // no odds saved at all (after Clear Data, say)
        premierLeagueAnswers(goalTeams("England", "England"));
        stats.start();
        waitUntilDone(stats);
        assertThat(odds.hasGames("soccer_epl")).isTrue();
        assertThat(json(odds.readGames("soccer_epl", 30).orElseThrow())).contains("\"gameId\":").contains("\"oddsId\":null");
    }

    @Test
    @SuppressWarnings("unchecked")
    void levelOnPointsIsDecidedByGoalDifferenceThenGoalsScored() throws Exception {
        tables.saveMatches("PL", "FINISHED", "{\"matches\":["
                + match(1, 9, 1, 0, "REGULAR_SEASON", "2026-08-16T14:00:00Z") + ","    // T1: 3 pts, +1, 1 scored
                + match(2, 9, 3, 2, "REGULAR_SEASON", "2026-08-16T14:00:00Z") + ","    // T2: 3 pts, +1, 3 scored
                + match(3, 9, 4, 0, "REGULAR_SEASON", "2026-08-16T14:00:00Z") + "]}"); // T3: 3 pts, +4
        Map<String, Object> out = new BasicJsonParser().parseMap(StatsJson.standingsJson(tables, "PL").orElseThrow());
        List<Map<String, Object>> table = (List<Map<String, Object>>)
                ((Map<String, Object>) ((List<Object>) out.get("standings")).get(0)).get("table");
        assertThat(table).extracting(r -> ((Map<String, Object>) r.get("team")).get("name"))
                .startsWith("T3", "T2", "T1");
    }

    @Test
    void aTeamsResultsAreTheSameEachTimeUntilNewOnesAreSaved() throws Exception {
        savedResults();
        String first = StatsJson.teamResults(tables, 1).orElseThrow();
        assertThat(StatsJson.teamResults(tables, 1)).contains(first);
    }

    @Test
    void clickingRefreshStatsTwiceDoesNotStartASecondRun() throws Exception {
        premierLeagueHasFixtures();
        premierLeagueAnswers(EMPTY);
        assertThat(stats.start()).isTrue();
        assertThat(stats.start()).isFalse();
        waitUntilDone(stats);
        assertThat(stats.status().done).isEqualTo(5);
    }

    @Test
    void otherLeaguesAreOffByDefaultSoAGermanClubCostsNoBundesligaCalls() throws Exception {
        MockEnvironment env = new MockEnvironment().withProperty("football.tournaments[0]", "epl");
        GoalApiClient plainClient = new GoalApiClient("k", api.url());
        GoalStats plainGoal = new GoalStats(plainClient, tables, store);
        Steward plainSteward = new Steward(List.of(new GoalApiAllowance()), new MemoryAllowanceStore());
        RefreshLists plainLists = GoalRefresh.lists(odds, tables, env, true);
        StatsRefreshService plain = new StatsRefreshService(plainGoal, odds, tables, store,
                GoalRefresh.endpoints(plainSteward, plainClient, plainGoal, plainLists, tables, store), plainLists);
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("England", "Germany", "Narnia"));
        plain.start();
        waitUntilDone(plain);
        assertThat(api.count(BL1 + "/results")).isZero();
        assertThat(api.count(BL1 + "/standings")).isZero();
        assertThat(plain.status().total).isEqualTo(7);   // PL x 5 + the 2 teams' squads
        assertThat(asMap(plain.estimate())).containsEntry("otherLeagues", 0);
    }

    @Test
    void withoutLeagueScorersEachExtraLeagueIsTwoCalls() throws Exception {
        StatsRefreshService fewer = service(false);
        premierLeagueHasFixtures();
        premierLeagueAnswers(goalTeams("Spain", "Spain"));
        api.answer(PD + "/results", 200, EMPTY);
        api.answer(PD + "/standings", 200, EMPTY);
        fewer.start();
        waitUntilDone(fewer);
        assertThat(fewer.status().total).isEqualTo(9);   // PL x 5 + La Liga results and table (listed once) + 2 squads
        assertThat(api.count(PD + "/top-scorers")).isZero();
    }

    @Test
    void damagedAnswersAreTreatedAsEmpty() throws Exception {
        tables.saveMatches("PL", "FINISHED", "{not json");
        assertThat(StatsJson.teamResults(tables, 1)).isEmpty();
        assertThat(StatsJson.standingsJson(tables, "PL")).isPresent();   // an empty table rather than an error
    }

    @Test
    void squadsAreFetchedForTeamsPlayingSoonAndNotAgainUntilTheyHavePlayed() throws Exception {
        premierLeagueHasFixtures();
        api.answer(PL + "/teams", 200, goalTeams("England", "England", "England", "England"));
        api.answer(PL + "/results", 200, EMPTY);
        api.answer(PL + "/standings", 200, EMPTY);
        api.answer(PL + "/top-scorers", 200, EMPTY);
        String soon = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.SECONDS).toString();
        String later = Instant.now().plus(Duration.ofDays(40)).truncatedTo(ChronoUnit.SECONDS).toString();
        api.answer(PL + "/fixtures", 200, "{\"data\":["
                + GoalStatsTest.game(900, "2026/2027", "SCHEDULED", "Club 1", 1, "Club 2", 2, soon, null, null) + ","
                + GoalStatsTest.game(901, "2026/2027", "SCHEDULED", "Club 3", 3, "Club 4", 4, later, null, null) + "]}");
        api.answer("/teams/g1/players", 200, "{\"data\":[{\"apiId\":\"10\",\"name\":\"Keeper One\",\"type\":\"Goalkeepers\"},"
                + "{\"apiId\":\"11\",\"name\":\"Striker One\",\"type\":\"Forwards\"},{\"name\":\"no id\"}]}");
        api.answer("/teams/g2/players", 200, EMPTY);

        stats.start();
        waitUntilDone(stats);
        assertThat(stats.status().errors).isEmpty();
        assertThat(stats.status().total).isEqualTo(7);   // PL x 5 + the squads of teams 1 and 2 (3 and 4 play in 40 days)
        assertThat(api.count("/teams/g3/players")).isZero();
        assertThat(StatsJson.squadJson(tables, 1).orElseThrow()).contains("\"name\":\"Keeper One\",\"position\":\"Goalkeepers\"")
                .contains("\"name\":\"Striker One\",\"position\":\"Forwards\"").doesNotContain("no id");
        assertThat(StatsJson.squadJson(tables, 2)).contains("{\"squad\":[]}");
        assertThat(StatsJson.squadJson(tables, 3)).isEmpty();

        stats.start();   // a second refresh, team 1 not played since: its squad isn't fetched again
        waitUntilDone(stats);
        assertThat(api.count("/teams/g1/players")).isEqualTo(1);
    }

    @Test
    void aSquadIsDueWhenNeverFetchedOrItsTeamHasPlayedSince() {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Db.update(store, "INSERT INTO teams (id, name) VALUES (1, 'Brentford'), (2, 'Peterborough'), (3, 'Oxford'), (4, 'Leeds'), "
                + "(8, 'Opponent A'), (9, 'Opponent B')");
        Db.update(store, "INSERT INTO goal_teams (goal_id, team_id) VALUES ('g1', 1), ('g2', 2), ('g3', 3), ('g4', 4)");
        java.util.function.BiConsumer<Object[], String> game = (t, status) -> Db.update(store,
                "INSERT INTO games (competition, kickoff_at, home_team_id, away_team_id, status) VALUES ('PL', ?, ?, ?, ?)",
                t[0], t[1], t[2], status);
        game.accept(new Object[] {now.minus(Duration.ofDays(3)).toString(), 1L, 8L}, "FINISHED");   // Brentford played before its squad
        game.accept(new Object[] {now.minus(Duration.ofDays(1)).toString(), 2L, 9L}, "FINISHED");   // Peterborough played since
        game.accept(new Object[] {now.plus(Duration.ofDays(2)).toString(), 1L, 2L}, "SCHEDULED");   // both play in 2 days
        game.accept(new Object[] {now.plus(Duration.ofDays(3)).toString(), 3L, 8L}, "SCHEDULED");   // Oxford in 3 days, no squad yet
        game.accept(new Object[] {now.plus(Duration.ofDays(20)).toString(), 4L, 9L}, "SCHEDULED");  // Leeds in 20 days
        api.answer("/teams/g1/players", 200, EMPTY);
        api.answer("/teams/g2/players", 200, EMPTY);
        endpoints.call(io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints::squad, 1L).fetch();
        endpoints.call(io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints::squad, 2L).fetch();
        clock.now = clock.now.plusSeconds(60);
        steward.publish(new io.github.freid001.sportsbettingassistant.model.actions.GameFinished("PL", 99, List.of(2L, 9L)));   // Peterborough played

        // Brentford: fetched, not played since, not due; Peterborough: played since, due; Oxford: never fetched, due;
        // Leeds: next plays in 20 days, not due. Soonest game first (What Fits takes them in this order)
        assertThat(stats.planner().squadsDue()).containsExactly(2L, 3L);
        // from fresh (Settings' usage box): every team playing in the next 2 weeks, saved or not; Leeds still too far off
        assertThat(lists.teamsPlayingSoon()).containsExactlyInAnyOrder(1L, 2L, 3L);
        // the squads breakdown (Settings): every team playing in the next 2 weeks, soonest first, each due or not
        assertThat(breakdown("squads")).extracting(c -> c.label() + (c.due() ? " due" : " skipped"))
                .containsExactly("Brentford · squad skipped", "Peterborough · squad due", "Oxford · squad due");
        assertThat(breakdown("squads").get(2).group()).startsWith("Playing ");
        // as the template answers it (/api/allowances/actions/squads/calls): normal priority, the 2 due numbered, no calls
        int calls = api.total();
        var answer = io.github.freid001.sportsbettingassistant.config.RefreshBreakdowns.of("squads", endpoints).answer(steward);
        assertThat(answer.priority()).isEqualTo(io.github.clockworkcastle.steward.Priority.NORMAL);
        assertThat(answer.calls().get(0).notDueBecause()).isEqualTo("saved after their last game");
        assertThat(answer.cost()).isEqualTo("up to 2 calls");
        assertThat(answer.calls()).extracting(c -> c.order() + " " + c.label())
                .containsExactly("null Brentford · squad", "1 Peterborough · squad", "2 Oxford · squad");
        assertThat(api.total()).as("no calls").isEqualTo(calls);
        // What Fits for 1 squad: the soonest game's team only; none picked: none
        assertThat(stats.planner().squadsToFetch(new StatsRefreshService.Parts(true, true, false, 1))).containsExactly(2L);
        assertThat(stats.planner().squadsToFetch(new StatsRefreshService.Parts(true, true, false, -1))).containsExactly(2L, 3L);
        assertThat(stats.planner().squadsToFetch(new StatsRefreshService.Parts(true, false, false, -1))).isEmpty();
    }

    @Test
    void refreshMatchesIsAPlanStewardPricesWithWhatFitsWhenItDoesntAllFit() {
        // the estimate hands Steward the parts and their calls; Steward answers the choices (110 left, 50 spare)
        var est = new StatsRefreshService.RefreshEstimate(6, 0, 6, 3, 75, 0, true, 6, false, true, 0, 0, List.of(), 0, 50,
                List.of(new io.github.clockworkcastle.steward.Estimate.Part("teams", 0),
                        new io.github.clockworkcastle.steward.Estimate.Part("fixtures", 6),
                        new io.github.clockworkcastle.steward.Estimate.Part("results", 6),
                        new io.github.clockworkcastle.steward.Estimate.Part("squads", 75)), null);
        io.github.clockworkcastle.steward.Steward steward = new io.github.clockworkcastle.steward.Steward(
                List.of(new io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance(50)),
                new io.github.clockworkcastle.steward.MemoryAllowanceStore());
        steward.hooks().said(io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance.NAME, 110L, 1000L, null);
        var offer = io.github.clockworkcastle.steward.StewardActions.of(steward, List.of(), List.of(
                io.github.freid001.sportsbettingassistant.model.actions.Teams.class,
                io.github.freid001.sportsbettingassistant.model.actions.Fixtures.class,
                io.github.freid001.sportsbettingassistant.model.actions.Results.class,
                io.github.freid001.sportsbettingassistant.model.actions.Squads.class)).estimate(est.parts().stream()
                        .map(p -> io.github.clockworkcastle.steward.StewardActions.Ask.of(p.action()).units(p.units())).toList());
        assertThat(offer.ask()).isTrue();
        assertThat(offer.choices()).extracting(c -> c.kind().name()).containsExactly("WHAT_FITS", "NOT_NOW");
        var fits = offer.choices().get(0);
        assertThat(fits.text()).isEqualTo("60 calls · squads 48 of the 75");
        assertThat(fits.parts()).extracting(p -> p.action() + " " + p.units()).containsExactly("teams 0", "fixtures 6", "results 6", "squads 48");
    }

    // ---- History (spec 001) ----

    private static final ZoneId UK_ZONE = ZoneId.of("Europe/London");

    @Test
    @SuppressWarnings("unchecked")
    void historyIsOffByDefaultAndItsCostIsShownPerLeague() {
        assertThat(StatsRefreshService.Parts.ALL.history()).as("a normal Refresh Matches doesn't fetch it").isFalse();
        assertThat(new StatsRefreshService.Parts(true, true).history()).isFalse();
        Map<String, Object> e = asMap(stats.estimate());
        // nothing saved yet: last season's 380 Premier League games, 100 a call, plus the call reaching the season before
        assertThat(e).containsEntry("historyCalls", 4L).containsEntry("reserveCalls", 50);
        List<Map<String, Object>> leagues = (List<Map<String, Object>>) e.get("historyLeagues");
        assertThat(leagues).hasSize(1);
        assertThat(leagues.get(0)).containsEntry("code", "PL").containsEntry("name", "Premier League")
                .containsEntry("calls", 4L).containsEntry("done", false);
    }

    @Test
    @SuppressWarnings("unchecked")
    void aLeagueWhoseHistoryIsFetchedCostsNothing() {
        endpoints.call(io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints::history, "PL", 1).fetchedBefore(Instant.now());   // Steward's fetch log says so
        Map<String, Object> e = asMap(stats.estimate());
        assertThat(e).containsEntry("historyCalls", 0L);
        assertThat(((List<Map<String, Object>>) e.get("historyLeagues")).get(0)).containsEntry("done", true);
    }

    @Test
    void historyStopsWhenTheCallsLeftWouldEatIntoTheLiveReserve() throws Exception {
        steward.hooks().said(GoalApiAllowance.NAME, 52L, 1000L, null);   // 52 left: below the optional floor (20%), so no history   // 52 left, 4 needed, 50 kept spare
        stats.start(new StatsRefreshService.Parts(false, false, true));
        waitUntilDone(stats);
        assertThat(stats.status().errors).anyMatch(m -> m.startsWith("History stopped before PL: 4 GOAL API calls needed, 0 remaining for optional work"));
        assertThat(asMap(stats.estimate())).as("still due").containsEntry("historyCalls", 4L);
    }

    @Test
    void historyWhenTickedIsFetchedAndMarkedDone() throws Exception {
        steward.hooks().said(GoalApiAllowance.NAME, 900L, 1000L, null);
        api.answer("/leagues/" + Competitions.GOAL_LEAGUES.get("PL") + "/results", 200, "{\"data\":["
                + GoalStatsTest.game(4001, "2025/2026", "FINISHED", "Club 1", 1, "Club 2", 2, "2025-09-13T14:00:00Z", "1-1", "0-0")
                + "],\"pagination\":{\"hasMore\":false}}");
        stats.start(new StatsRefreshService.Parts(false, false, true));
        waitUntilDone(stats);
        assertThat(asMap(stats.estimate())).as("complete: Steward has it logged").containsEntry("historyCalls", 0L);
        assertThat(endpoints.calls(GoalEndpoints::history).forEach("league", List.of("PL")).due()).isEmpty();
    }

}
