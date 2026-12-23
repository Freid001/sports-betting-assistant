package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsEndpoints;
import io.github.clockworkcastle.quartermaster.repository.Store;

/** odds spec (odds-endpoints-save): each Odds API response is saved with its fetch by Steward, and logged. */
class OddsSavingTest {

    private static final String SPORTS = "[{\"key\":\"soccer_epl\"}]";
    private static final String ONE_MATCH = "[{\"id\":\"e1\",\"sport_key\":\"soccer_epl\",\"sport_title\":\"EPL\","
            + "\"commence_time\":\"2030-01-01T15:00:00Z\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[{\"key\":\"skybet\","
            + "\"title\":\"Sky Bet\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8},{\"name\":\"Chelsea\",\"price\":4.5},"
            + "{\"name\":\"Draw\",\"price\":3.6}]}]}]}]";
    private static final Map<String, String> ONE_CREDIT = Map.of("x-requests-last", "1", "x-requests-remaining", "499");

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    MockEnvironment env;
    Steward steward;
    OddsCache.Wired app;

    @BeforeEach
    void open() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        env = new MockEnvironment().withProperty("football.tournaments[0]", "epl");
        steward = OddsCache.steward();
        app = OddsCache.wired(api, store, env, steward);
    }

    @AfterEach
    void close() {
        api.close();
        store.close();
    }

    /** Whether Steward's fetch log has this match-odds call. */
    private boolean logged(String bookmakers) {
        return app.endpoints().call(OddsEndpoints.class, o -> o.odds("soccer_epl", "h2h", bookmakers, 30)).due().age() != null;
    }

    @Test
    void aRefreshIsSavedWithItsFetchAndLogged() {
        api.answer("/sports/soccer_epl/odds", 200, ONE_MATCH, ONE_CREDIT);
        app.calls().odds("soccer_epl", "h2h", "skybet", 30);   // the call alone: Steward's saver saves it

        assertThat(app.odds().eventCount("soccer_epl")).isEqualTo(1);
        assertThat(app.odds().hasFixtures("soccer_epl")).isTrue();
        assertThat(logged("skybet")).as("in Steward's fetch log").isTrue();
        assertThat(api.count("/sports/soccer_epl/odds")).isEqualTo(1);
    }

    @Test
    void aRefusedRefreshKeepsWhatsSavedAndIsntLogged() {
        api.answer("/sports/soccer_epl/odds", 200, ONE_MATCH, ONE_CREDIT);
        app.calls().odds("soccer_epl", "h2h", "skybet", 30);
        api.answer("/sports/soccer_epl/odds", 429, "{\"message\":\"too many\"}");

        assertThatThrownBy(() -> app.calls().odds("soccer_epl", "h2h", "skybet,betfair", 30)).isInstanceOf(OddsRefused.class);
        assertThat(app.odds().eventCount("soccer_epl")).as("kept").isEqualTo(1);
        assertThat(logged("skybet,betfair")).as("a refusal isn't logged").isFalse();
    }

    @Test
    void anEmptyRefreshKeepsTheMatchesNotStarted() {
        api.answer("/sports/soccer_epl/odds", 200, ONE_MATCH, ONE_CREDIT);
        app.calls().odds("soccer_epl", "h2h", "skybet", 30);
        api.answer("/sports/soccer_epl/odds", 200, "[]", ONE_CREDIT);
        app.calls().odds("soccer_epl", "h2h", "skybet", 30);

        assertThat(app.odds().eventCount("soccer_epl")).isEqualTo(1);
        assertThat(api.count("/sports/soccer_epl/odds")).as("always fresh: asked both times").isEqualTo(2);
    }

    @Test
    void theFreeListIsAskedAtMostEvery30MinutesEvenAfterARestart() {
        api.answer("/sports", 200, SPORTS);
        api.answer("/sports/soccer_epl/events", 200, ONE_MATCH);
        app.odds().listMatches(30, false);
        assertThat(app.odds().eventCount("soccer_epl")).isEqualTo(1);

        OddsCache.Wired restarted = OddsCache.wired(api, store, env, steward);   // a new app, the same fetch log
        assertThat(restarted.odds().listMatches(30, false)).isEmpty();
        assertThat(api.count("/sports/soccer_epl/events")).isEqualTo(1);

        restarted.odds().listMatches(30, true);                                  // forced: whatever its age
        assertThat(api.count("/sports/soccer_epl/events")).isEqualTo(2);
    }

    @Test
    void extraMarketsAndABetWindowAreLoggedApart() {
        String e1 = ONE_MATCH.substring(1, ONE_MATCH.length() - 1);   // one event, as its own call answers
        api.answer("/sports/soccer_epl/events/e1/odds", 200, e1, ONE_CREDIT);
        app.calls().extraMarkets("soccer_epl", "e1", "h2h", "skybet");
        app.calls().betWindow("soccer_epl", "e1", "h2h", "skybet", "HT");

        assertThat(app.endpoints().call(OddsEndpoints.class, o -> o.extraMarkets("soccer_epl", "e1", "h2h", "skybet")).due().age()).isNotNull();
        assertThat(app.endpoints().call(OddsEndpoints.class, o -> o.betWindow("soccer_epl", "e1", "h2h", "skybet", "HT")).due().age()).isNotNull();
        assertThat(app.endpoints().call(OddsEndpoints.class, o -> o.betWindow("soccer_epl", "e1", "h2h", "skybet", "60")).due().age())
                .as("another window: not fetched").isNull();
        assertThat(app.odds().live("e1", "skybet").points()).containsOnlyKeys("HT");
    }

    /** The Odds API is called only through Steward's endpoints (OddsCalls); its allowance's own balance check aside. */
    @Test
    void nothingCallsTheOddsApiAroundSteward() throws IOException {
        Path main = Path.of("src/main/java/io/github/freid001/sportsbettingassistant");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(main)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                String file = main.relativize(p).toString().replace('\\', '/');
                if (file.equals("vendor/theoddsapi/OddsCalls.java") || file.equals("vendor/theoddsapi/OddsApiAllowance.java")) {
                    continue;   // the endpoints' calls; Steward's free balance check
                }
                if (Files.readString(p).contains("client.get(") || Files.readString(p).contains("odds.get(\"/")) {
                    found.add(file);
                }
            }
        }
        assertThat(found).as("calls The Odds API itself").isEmpty();
    }
}
