package io.github.freid001.sportsbettingassistant.service;

import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.LEAGUE;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.data;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.fixture;
import static io.github.freid001.sportsbettingassistant.service.LiveServiceTest.statsBody;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.stream.Stream;
import java.util.ArrayList;
import java.nio.file.Files;
import java.io.IOException;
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

    // ---------------------------------------------------------------- when they're due (Steward asks Live Stats)

    private static boolean due(EndpointCall call) {
        return call.due().due();
    }

    /** g1 being played, followed and refreshed once (with Settings: Live Refresh 5 minutes, commentary on). */
    private GoalRefresh.Live refreshed(FakeApi api, Map<String, Object> f) {
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        GoalRefresh.Live wiring = live(api, LiveServiceTest.steward(api, 900, new MemoryAllowanceStore()));
        LiveService live = wiring.service().get();
        SettingsService settings = SettingsService.on(store);
        settings.setLiveRefreshMinutes(5);
        live.setSettings(settings);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        live.tick();
        return wiring;
    }

    @Test
    void statsAndScoresAreDueEveryLiveRefresh() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        GoalRefresh.Live wiring = refreshed(api, f);
        LiveService live = wiring.service().get();
        Instant at = live.lastRefresh;

        live.clock = () -> at.plus(Duration.ofMinutes(4));
        assertThat(due(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).as("4 minutes on").isFalse();
        assertThat(due(wiring.endpoints().call(GoalEndpoints::day, LEAGUE, String.valueOf(f.get("matchDate"))))).isFalse();
        live.clock = () -> at.plus(Duration.ofMinutes(5));
        assertThat(due(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).as("5 minutes on").isTrue();
        assertThat(due(wiring.endpoints().call(GoalEndpoints::day, LEAGUE, String.valueOf(f.get("matchDate"))))).isTrue();
    }

    @Test
    void commentaryIsDueWithTheRefresh() {
        FakeApi api = new FakeApi();
        GoalRefresh.Live wiring = refreshed(api, fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true));
        LiveService live = wiring.service().get();
        Instant at = live.lastRefresh;

        live.clock = () -> at.plus(Duration.ofMinutes(4));
        assertThat(due(wiring.endpoints().call(GoalEndpoints::commentary, "g1"))).isFalse();
        live.clock = () -> at.plus(Duration.ofMinutes(5));
        assertThat(due(wiring.endpoints().call(GoalEndpoints::commentary, "g1"))).isTrue();
    }

    @Test
    void atHalfTimeNothingIsDueUntilTheSecondHalf() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(50)), "LIVE", true);
        f.put("matchMinute", "HT");
        GoalRefresh.Live wiring = refreshed(api, f);                   // its half-time read
        LiveService live = wiring.service().get();
        Instant at = live.lastRefresh;
        long statsCalls = api.callsTo("/statistics");

        for (int minutes : new int[] {5, 10}) {
            live.clock = () -> at.plus(Duration.ofMinutes(minutes));
            assertThat(due(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).as(minutes + " minutes into half time").isFalse();
            assertThat(due(wiring.endpoints().call(GoalEndpoints::commentary, "g1"))).isFalse();
        }
        Map<String, Object> second = new java.util.LinkedHashMap<>(f);
        second.put("matchMinute", "46");                                 // the second half has started
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(second));
        live.clock = () -> at.plus(Duration.ofMinutes(15));
        live.tick();
        assertThat(api.callsTo("/statistics")).as("read again at the first refresh after it").isEqualTo(statsCalls + 1);
    }

    @Test
    void aFinishedGamesStatsAreNeverDueAgain() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(115)), "FT", false);
        f.put("homeTeamScore", "2");
        f.put("awayTeamScore", "1");
        f.put("matchMinute", "FT");
        GoalRefresh.Live wiring = refreshed(api, f);                   // its final stats
        LiveService live = wiring.service().get();
        assertThat(live.match("g1").stats().fin()).isEqualTo(true);
        Instant at = live.lastRefresh;

        live.clock = () -> at.plus(Duration.ofMinutes(5));
        assertThat(due(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).isFalse();
        long statsCalls = api.callsTo("/statistics");
        live.tick();
        assertThat(api.callsTo("/statistics")).as("no call for it").isEqualTo(statsCalls);
    }

    @Test
    void withDataRefreshOffNoLiveCallIsDue() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        GoalRefresh.Live wiring = refreshed(api, f);
        LiveService live = wiring.service().get();
        SettingsService.on(store).setLiveRefreshMinutes(0);             // Data Refresh: Off
        live.lastRefresh = null;

        assertThat(due(wiring.endpoints().call(GoalEndpoints::liveStats, "g1"))).isFalse();
        assertThat(due(wiring.endpoints().call(GoalEndpoints::day, LEAGUE, String.valueOf(f.get("matchDate"))))).isFalse();
        assertThat(due(wiring.endpoints().call(GoalEndpoints::commentary, "g1"))).isFalse();
    }

    @Test
    void todaysGamesAreDueAfterThreeHours() {
        FakeApi api = new FakeApi();
        GoalRefresh.Live wiring = live(api, LiveServiceTest.steward(api, 900, new MemoryAllowanceStore()));
        EndpointCall listedAt9 = wiring.endpoints().call(GoalEndpoints::todaysGames, LEAGUE, "2026-12-19");
        EndpointCall listedAt9Before = wiring.endpoints().call(GoalEndpoints::todaysGames, LEAGUE, "2026-12-20");
        listedAt9.fetchedBefore(Instant.now().minus(Duration.ofHours(3)).plus(Duration.ofMinutes(1)));   // "11:59"
        listedAt9Before.fetchedBefore(Instant.now().minus(Duration.ofHours(3)).minus(Duration.ofMinutes(1)));   // "12:01"

        assertThat(due(listedAt9)).isFalse();
        assertThat(due(listedAt9Before)).as(String.valueOf(listedAt9Before.due())).isTrue();
    }

    /** live-stats-endpoints: GOAL API is called only through Steward's endpoints (GoalCalls, in vendor/goalapi). */
    @Test
    void nothingCallsGoalApiAroundSteward() throws IOException {
        Path main = Path.of("src/main/java/io/github/freid001/sportsbettingassistant");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(main)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String file = main.relativize(p).toString().replace('\\', '/');
                if (file.startsWith("vendor/goalapi/") || file.equals("config/BettingApis.java")) {
                    continue;   // GOAL API's own classes; Settings' Test Key check
                }
                if (Files.readString(p).contains("getJson(")) {
                    found.add(file);
                }
            }
        }
        assertThat(found).as("calls GOAL API itself").isEmpty();
    }

    @Test
    void aGameLiveStatsNoLongerKeepsLeavesNothingInStewardsFetchLog() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofDays(2)), "FT", false);   // 2 days ago, no points saved
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        GoalRefresh.Live wiring = live(api, LiveServiceTest.steward(api, 900, new MemoryAllowanceStore()));
        EndpointCall stats = wiring.endpoints().call(GoalEndpoints::liveStats, "g1");
        stats.fetchedBefore(Instant.now().minus(Duration.ofDays(2)));

        wiring.service().get().loadFixtures(true);                    // kept a day without points: dropped

        assertThat(age(stats)).as("its note gone").isNull();
    }
}
