package io.github.freid001.sportsbettingassistant.controller;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.service.RefreshLists;
import java.util.List;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.ErrorResponseException;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.PlayerRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.StatsRefreshService;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.MovingClock;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;
import io.github.freid001.sportsbettingassistant.support.Db;

/** The match page's data: read from the tables, "Not saved yet" when missing, head to head on demand. */
class FootballStatsControllerTest {

    StewardEndpoints endpoints;

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    FootballRepository tables;
    FootballStatsController controller;

    /** GOAL API's head to head for g65 v g63: two finished meetings and one not played yet. */
    private static final String H2H = "{\"data\":{\"matches\":["
            + "{\"match_date\":\"2026-02-11\",\"match_time\":\"20:00\",\"match_status\":\"Finished\",\"league_name\":\"Premier League\","
            + "\"match_hometeam_name\":\"Manchester City\",\"match_awayteam_name\":\"Fulham\",\"match_hometeam_score\":\"3\",\"match_awayteam_score\":\"1\"},"
            + "{\"match_date\":\"2025-10-02\",\"match_time\":\"15:00\",\"match_status\":\"Finished\",\"league_name\":\"Premier League\","
            + "\"match_hometeam_name\":\"Fulham\",\"match_awayteam_name\":\"Manchester City\",\"match_hometeam_score\":\"2\",\"match_awayteam_score\":\"2\"},"
            + "{\"match_date\":\"2026-12-01\",\"match_status\":\"\",\"match_hometeam_score\":\"\",\"match_awayteam_score\":\"\"}]}}";
    private static final String H2H_PATH = "/h2h/g65/g63/direct";

    /** A saved fixture (id) between Man City (65) and Fulham (63), whose GOAL API ids are known. */
    /** A saved fixture (GOAL API's apiId), and our id for it. */
    private long fixture(long id) {
        tables.saveMatches("PL", "SCHEDULED", "{\"matches\":[{\"id\":" + id + ",\"status\":\"SCHEDULED\",\"utcDate\":\"2026-12-01T20:00:00Z\","
                + "\"homeTeam\":{\"id\":65,\"name\":\"Manchester City\"},\"awayTeam\":{\"id\":63,\"name\":\"Fulham\"}}]}");
        tables.saveGoalId("g65", 65);
        tables.saveGoalId("g63", 63);
        return new GameRepository(store).game(GameRepository.GOAL_NUMBER, String.valueOf(id)).orElseThrow();
    }

    MovingClock clock = new MovingClock(Instant.now());   // Steward's time: moved a week on

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        MockEnvironment env = new MockEnvironment();
        GoalApiClient client = new GoalApiClient("k", api.url());
        GoalStats goal = new GoalStats(client, tables, store);
        OddsCacheService odds = OddsCache.of(api, store, env);
        Steward steward = new Steward(List.of(new GoalApiAllowance()), new MemoryAllowanceStore(), clock);
        RefreshLists lists = GoalRefresh.lists(odds, tables, env, true);
        StewardEndpoints endpoints = GoalRefresh.endpoints(steward, client, goal, lists, tables, store);
        StatsRefreshService refresh = new StatsRefreshService(goal, odds, tables, store, endpoints, lists);
        this.endpoints = endpoints;
        controller = new FootballStatsController(goal, refresh, tables, endpoints);
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }


    @Test
    void missingDataSaysClickRefreshStats() {
        assertThat(status(() -> controller.competitionMatches("PL", "SCHEDULED"))).isEqualTo(404);
        assertThatThrownBy(() -> controller.standings("PL")).isInstanceOf(ErrorResponseException.class)
                .satisfies(e -> assertThat(((ErrorResponseException) e).getBody().getDetail()).contains("Refresh Matches"));
        assertThat(status(() -> controller.teamMatches(57))).isEqualTo(404);
        assertThat(status(() -> controller.teamSquad(57))).isEqualTo(404);   // squad not saved yet
        tables.saveSquad(57, "{\"squad\":[{\"id\":1,\"name\":\"Bukayo Saka\",\"position\":\"Offence\"}]}");
        assertThat(json(controller.teamSquad(57))).startsWith("{\"data\":{\"items\":[{")
                .contains("\"name\":\"Bukayo Saka\",\"position\":\"Offence\"");
        assertThat(json(controller.scorers("PL"))).isEqualTo(
                "{\"data\":{\"competition\":null,\"scorers\":[],\"updatedAt\":null}}");   // optional: empty, not an error
    }

    @Test
    void savedDataIsServedWithoutCalls() {
        String arsenal = "{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\"}";
        String spurs = "{\"id\":73,\"name\":\"Tottenham Hotspur FC\",\"shortName\":\"Tottenham\"}";
        // fixtures with a confirmed time (TIMED) still count as scheduled
        tables.saveMatches("PL", "SCHEDULED", "{\"competition\":{\"name\":\"Premier League\",\"type\":\"LEAGUE\"},"
                + "\"matches\":[{\"id\":9,\"status\":\"TIMED\",\"utcDate\":\"2026-11-22T16:30:00Z\",\"homeTeam\":" + arsenal
                + ",\"awayTeam\":" + spurs + ",\"score\":{\"fullTime\":{\"home\":null,\"away\":null}}}]}");
        tables.saveMatches("PL", "FINISHED", "{\"matches\":[{\"id\":8,\"status\":\"FINISHED\",\"utcDate\":\"2026-11-01T15:00:00Z\","
                + "\"homeTeam\":" + spurs + ",\"awayTeam\":" + arsenal
                + ",\"score\":{\"fullTime\":{\"home\":1,\"away\":2},\"halfTime\":{\"home\":0,\"away\":1}}}]}");
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":1,\"name\":\"Saka\"},\"team\":" + arsenal
                + ",\"goals\":7,\"assists\":3,\"penalties\":1,\"playedMatches\":11}]}");

        String fixtures = json(controller.competitionMatches("PL", "SCHEDULED"));
        long game = new GameRepository(store).game(GameRepository.GOAL_NUMBER, "9").orElseThrow();   // our id for GOAL API's game 9
        assertThat(fixtures).contains("\"id\":" + game + ",").contains("\"status\":\"TIMED\"")
                .contains("\"homeTeam\":{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\"")
                .contains("\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\",\"type\":\"LEAGUE\"}");
        long saka = new PlayerRepository(store).player(PlayerRepository.GOAL_SCORER, "1").orElseThrow();   // our id for him
        assertThat(json(controller.scorers("PL"))).contains("\"player\":{\"id\":" + saka + ",\"name\":\"Saka\",")
                .contains("\"team\":{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\"}")
                .contains("\"goals\":7").contains("\"playedMatches\":11");
        assertThat(json(controller.teamMatches(57))).contains("\"id\":" + new GameRepository(store).game(GameRepository.GOAL_NUMBER, "8").orElseThrow())
                .contains("\"score\":{\"fullTime\":{\"home\":1,\"away\":2},\"halfTime\":{\"home\":0,\"away\":1}}");
        assertThat(json(controller.standings("PL"))).contains("\"position\":1");
        assertThat(api.requests).isEmpty();
    }

    @Test
    void headToHeadIsFetchedOnceThenKeptForAWeek() {
        long game = fixture(123);
        api.answer(H2H_PATH, 200, H2H);
        String first = json(controller.headToHead(game));
        assertThat(first).contains("\"numberOfMatches\":2").contains("\"totalGoals\":8").contains("\"home\":3,\"away\":1")
                .contains("\"utcDate\":\"2026-02-11T20:00:00Z\"");
        assertThat(json(controller.headToHead(game))).isEqualTo(first);
        assertThat(api.count(H2H_PATH)).isEqualTo(1);

        clock.forward(Duration.ofDays(8));
        controller.headToHead(game);                                  // a week later: fetched again
        assertThat(api.count(H2H_PATH)).isEqualTo(2);
    }

    @Test
    void anOldHeadToHeadIsUsedIfTheApiRefuses() {
        long game = fixture(5);
        api.answer(H2H_PATH, 200, H2H);
        api.answer(H2H_PATH, 429, "{\"message\":\"slow down\"}");
        controller.headToHead(game);
        clock.forward(Duration.ofDays(8));
        assertThat(json(controller.headToHead(game))).contains("\"numberOfMatches\":2");   // the old copy
        assertThat(api.count(H2H_PATH)).as("asked again, refused").isEqualTo(2);

        // nothing saved and the API refuses: an error; a fixture we don't know: no meetings, no call
        Db.update(store, "DELETE FROM head_to_head");
        assertThatThrownBy(() -> controller.headToHead(game)).isInstanceOf(IllegalStateException.class);   // 503
        long calls = api.requests.size();
        assertThat(json(controller.headToHead(6))).contains("\"numberOfMatches\":0");
        assertThat(api.requests).hasSize((int) calls);
    }

    @Test
    void badCodesAndStatusesAreRefused() {
        assertThatThrownBy(() -> controller.standings("pl;x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> controller.competitionMatches("PL", "LIVE")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theRefreshEstimateIsServedWithoutCalls() {
        assertThat(json(controller.refreshEstimate())).contains("\"competitions\":").contains("\"active\":")
                .contains("\"statsCalls\":").contains("\"squads\":").contains("\"players\":").contains("\"gamesKnown\":")
                .contains("\"parts\":");   // what Steward prices (no total of its own)
        assertThat(api.total()).as("no GOAL API calls").isZero();
    }

    @Test
    void refreshStatusIsReported() throws InterruptedException {
        assertThat(controller.refreshStatus().data().running).isFalse();
        assertThat(controller.startRefresh(true, true, true, false, -1)).isNotNull();   // results, squads, players; no history
        long end = System.currentTimeMillis() + 5_000;   // let it finish before the temp folder is removed
        while (controller.refreshStatus().data().running && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
        assertThat(controller.refreshStatus().data().step).isEqualTo("Done");
    }

    /** The status an endpoint's error answers with (a 404 for nothing saved). */
    private static int status(Runnable call) {
        try {
            call.run();
            return 200;
        } catch (ErrorResponseException e) {
            return e.getStatusCode().value();
        }
    }
}
