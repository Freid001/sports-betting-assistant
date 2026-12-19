package io.github.freid001.sportsbettingassistant.service;

import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.LEAGUE;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.data;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.fixture;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.statsBody;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.EndpointCall;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.service.LiveServiceTest.FakeApi;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;

/** Live Stats' calls as Steward endpoints (live-stats-endpoints): fetched, saved and logged by Steward. */
class LiveEndpointsTest {

    @TempDir
    Path tmp;
    Store store;

    @BeforeEach
    void openStore() {
        store = TempStore.in(tmp);
    }

    @AfterEach
    void closeStore() {
        store.close();
    }

    /** The app's live service on GoalEndpoints run by this Steward; refreshes only when the test calls tick(). */
    private GoalRefresh.Live live(FakeApi api, Steward steward) {
        GoalRefresh.Live wiring = GoalRefresh.live(steward, api, store);
        MockEnvironment env = new MockEnvironment().withProperty("goal-api.leagues.epl", LEAGUE);
        LiveService live = new LiveService(api, wiring.goal(), wiring.endpoints(), env, store, 5, 20, 50);
        wiring.service().set(live);
        live.setSteward(steward);
        live.setTasks(r -> { });
        return wiring;
    }

    /** How long ago Steward's fetch log says this call was fetched, or null if never. */
    private static Duration age(EndpointCall call) {
        return call.due().age();
    }

    @Test
    void aLiveRefreshIsInStewardsFetchLog() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        String date = String.valueOf(f.get("matchDate"));
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + date, data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        GoalRefresh.Live wiring = live(api, LiveServiceTest.steward(api, 900, new MemoryAllowanceStore()));
        LiveService live = wiring.service().get();

        live.loadFixtures(true);
        live.track(List.of("g1"));
        live.tick();

        assertThat(age(wiring.endpoints().call(GoalEndpoints::todaysGames, LEAGUE, date))).as("today's games").isLessThan(Duration.ofMinutes(1));
        assertThat(age(wiring.endpoints().call(GoalEndpoints::day, LEAGUE, date))).as("the day's games").isLessThan(Duration.ofMinutes(1));
        assertThat(age(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).as("g1's stats").isLessThan(Duration.ofMinutes(1));
        assertThat(live.match("g1").stats()).as("saved where the page reads them").isNotNull();
        assertThat(live.match("g1").fixture().homeScore()).isEqualTo("1");
    }

    @Test
    void anEmptyStatsAnswerKeepsWhatsSaved() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = live(api, LiveServiceTest.steward(api, 900, new MemoryAllowanceStore())).service().get();
        live.loadFixtures(true);
        live.track(List.of("g1"));
        live.tick();
        var before = live.match("g1").stats();

        api.answers.put("/fixtures/g1/statistics", Map.of("data", Map.of()));   // GOAL API sends no stats this time
        live.lastRefresh = null;                                              // the next refresh is due
        live.tick();

        var after = live.match("g1").stats();
        assertThat(after.rows()).as("the saved shots stay").isEqualTo(before.rows()).isNotEmpty();
        assertThat(after.stale()).as("marked stale").isTrue();
    }
}
