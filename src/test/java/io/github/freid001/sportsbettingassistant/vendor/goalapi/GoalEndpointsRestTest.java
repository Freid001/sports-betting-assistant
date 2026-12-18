package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.config.StatsProperties;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.service.RefreshLists;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import io.github.freid001.sportsbettingassistant.support.MovingClock;
import io.github.freid001.sportsbettingassistant.support.TempStore;

/**
 * goal-endpoints-rest: History, line-ups and highlights are Steward endpoints, due by Steward's fetch log and the
 * savers (FakeServer: no real calls).
 */
class GoalEndpointsRestTest {

    static final String FIXTURE = "fx-77";
    static final String NO_PLAYERS = "{\"data\":{\"home\":{},\"away\":{}}}";
    static final String PLAYERS = "{\"data\":{\"home\":{\"startingLineups\":[{\"playerName\":\"A Keeper\",\"playerPosition\":\"Goalkeeper\"}]},"
            + "\"away\":{\"startingLineups\":[{\"playerName\":\"B Keeper\",\"playerPosition\":\"Goalkeeper\"}]}}}";

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    Steward steward;
    MovingClock clock = new MovingClock(java.time.Instant.now());
    StewardEndpoints endpoints;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        FootballRepository tables = new FootballRepository(store);
        GoalApiClient client = new GoalApiClient("k", api.url());
        GoalStats goal = new GoalStats(client, tables, store);
        steward = new Steward(List.of(new GoalApiAllowance()), new MemoryAllowanceStore(), clock);
        steward.said(GoalApiAllowance.NAME, 1000L, 1000L, null);   // the API's count is known: optional History may run
        RefreshLists lists = new RefreshLists(null, tables, new StatsProperties(true, false, null));
        endpoints = GoalRefresh.endpoints(steward, client, goal, lists, tables, store);
        tables.saveMatches("PL", "SCHEDULED", "{\"matches\":[{\"id\":501,\"goalId\":\"" + FIXTURE + "\",\"status\":\"SCHEDULED\","
                + "\"utcDate\":\"2026-12-20T15:00:00Z\",\"homeTeam\":{\"id\":65,\"name\":\"Manchester City\"},"
                + "\"awayTeam\":{\"id\":63,\"name\":\"Fulham\"}}]}");
        assertThat(new GameRepository(store).game(GameRepository.GOAL, FIXTURE)).as("the game, linked to GOAL API's fixture").isPresent();
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void lineUpsStayDueUntilTheyreOutThenAreNeverFetchedAgain() {
        api.answer("/fixtures/" + FIXTURE + "/lineups", 200, NO_PLAYERS);
        endpoints.read(GoalEndpoints::lineups, FIXTURE, () -> null);
        endpoints.read(GoalEndpoints::lineups, FIXTURE, () -> null);
        assertThat(api.count("/fixtures/" + FIXTURE + "/lineups")).as("not out yet: asked each time").isEqualTo(2);

        api.answer("/fixtures/" + FIXTURE + "/lineups", 200, PLAYERS);
        endpoints.read(GoalEndpoints::lineups, FIXTURE, () -> null);
        endpoints.read(GoalEndpoints::lineups, FIXTURE, () -> null);
        assertThat(api.count("/fixtures/" + FIXTURE + "/lineups")).as("out: saved, then read from there").isEqualTo(3);
    }

    @Test
    void highlightsStayDueUntilAVideoIsFound() {
        api.answer("/videos/match/" + FIXTURE, 200, "{\"data\":[]}");
        endpoints.read(GoalEndpoints::highlights, FIXTURE, () -> null);
        api.answer("/videos/match/" + FIXTURE, 200, "{\"data\":[{\"url\":\"https://example.com/v\",\"title\":\"Goals\"}]}");
        endpoints.read(GoalEndpoints::highlights, FIXTURE, () -> null);
        endpoints.read(GoalEndpoints::highlights, FIXTURE, () -> null);
        assertThat(api.count("/videos/match/" + FIXTURE)).isEqualTo(2);
    }

    @Test
    void historyIsDueAgainOnceANewSeasonStarts() {
        api.answer(GoalStatsTest.PL + "/results", 200, "{\"data\":[],\"pagination\":{\"hasMore\":false}}");
        endpoints.calls(GoalEndpoints::history).fetch(new Object[] {"PL", 1});
        assertThat(due()).as("complete").isFalse();
        clock.forward(java.time.Duration.ofDays(200));
        steward.publish(new NewSeason());
        assertThat(due()).as("a new season").isTrue();
    }

    private boolean due() {
        return !endpoints.calls(GoalEndpoints::history).forEach("league", List.of("PL")).due().isEmpty();
    }
}
