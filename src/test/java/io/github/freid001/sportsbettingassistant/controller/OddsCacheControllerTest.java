package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.SettingsService;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import org.springframework.web.ErrorResponseException;

class OddsCacheControllerTest {

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    OddsCacheController controller;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        MockEnvironment env = new MockEnvironment().withProperty("football.tournaments[0]", "epl")
                .withProperty("odds-api.bookmakers.skybet", "alternate_totals,btts")   // as in application.yaml
                .withProperty("odds-api.bookmakers.betway", "alternate_totals,btts,alternate_totals_corners,alternate_totals_cards");
        controller = new OddsCacheController(new OddsCacheService(new TheOddsApiOdds(new OddsApiClient("k", api.url())), store, env));
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void competitionsSwitchedOffInSettingsAreLeftOutOfEveryRefreshButStillListed() {
        MockEnvironment env = new MockEnvironment().withProperty("football.tournaments[0]", "epl")
                .withProperty("football.tournaments[1]", "fifa_world_cup");
        OddsCacheService cache = new OddsCacheService(new TheOddsApiOdds(new OddsApiClient("k", api.url())), store, env);
        var settings = SettingsService.on(store);
        cache.setSettings(settings);
        OddsCacheController c = new OddsCacheController(cache);
        assertThat(c.tournaments().data().items()).containsExactly("soccer_epl", "soccer_fifa_world_cup");   // all on to start with

        settings.setCompetitionsOff(List.of("soccer_fifa_world_cup"));
        assertThat(c.tournaments().data().items()).containsExactly("soccer_epl");
        assertThat(c.allTournaments().data().items()).hasSize(2);
        assertThat(c.allTournaments().data().items().get(1)).isEqualTo(new OddsCacheController.Tournament("soccer_fifa_world_cup", "fifa_world_cup", false, 48));
        assertThat(c.allTournaments().data().items().get(0).teams()).isEqualTo(20);   // the Premier League
        assertThat(c.allTournaments().data().items().get(0).on()).isTrue();

        settings.setCompetitionsOff(List.of());
        assertThat(c.tournaments().data().items()).hasSize(2);
    }

    @Test
    void quotaReadsTheCreditHeaders() {
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "481", "x-requests-used", "19"));
        var answer = controller.quota();
        assertThat(answer.data()).isEqualTo(new OddsCacheController.Quota("481", "19", true));
        assertThat(answer.meta().source()).isEqualTo("The Odds API");
        assertThat(answer.meta().usage().remaining()).isEqualTo(481L);                         // meta: the credits left
        assertThat(answer.meta().usage().resetsAt()).endsWith("-01T00:00:00Z");           // on the 1st (UTC)
    }

    @Test
    void readingSomethingNotSavedSays404() {
        assertThatThrownBy(() -> controller.read("soccer_epl")).isInstanceOf(ErrorResponseException.class)
                .satisfies(e -> {
                    assertThat(((ErrorResponseException) e).getStatusCode().value()).isEqualTo(404);
                    assertThat(((ErrorResponseException) e).getBody().getDetail()).contains("Refresh it first");
                });
    }

    @Test
    void refreshThenReadAndList() {
        api.answer("/sports/soccer_epl/odds", 200, "[]");
        assertThat(controller.refresh("soccer_epl", "h2h", "skybet", 30).data().sport()).isEqualTo("soccer_epl");
        assertThat(controller.read("soccer_epl").data().events()).isEmpty();
        assertThat(controller.list().data().items()).containsExactly("soccer_epl");
        assertThat(controller.tournaments().data().items()).containsExactly("soccer_epl");
    }

    @Test
    void refreshAllReturnsTheSummary() {
        api.answer("/sports", 200, "[]");
        assertThat(controller.refreshAll("h2h", "skybet", 30).data().items()).extracting(OddsAnswers.Refreshed::status).contains("inactive");
    }

    @Test
    void badInputIsRefused() {
        assertThatThrownBy(() -> controller.read("../x")).isInstanceOf(IllegalArgumentException.class);   // ApiErrors makes it a 400
    }

    @Test
    void theExtraMarketsAreListedForThePopUp() {
        assertThat(controller.extraMarkets().data().get("skybet")).contains("btts", "alternate_totals");
        assertThat(controller.extraMarkets().data().get("betway")).contains("alternate_totals_corners", "alternate_totals_cards");
    }
}
