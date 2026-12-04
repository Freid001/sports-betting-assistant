package io.github.freid001.sportsbettingassistant.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** Settings' "Check" for The Odds API's key: the free sports list, through the odds provider. */
class BettingApisTest {

    FakeServer api;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
    }

    @AfterEach
    void stop() {
        api.close();
    }

    private BettingApis.OddsApiKey check(String key) {
        var beans = new StaticListableBeanFactory(Map.of("odds", new TheOddsApiOdds(new OddsApiClient(key, api.url()))));
        return new BettingApis.OddsApiKey(beans.getBeanProvider(OddsProvider.class));
    }

    @Test
    void aWorkingKeySaysHowManyCreditsAreLeftForFree() {
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "481"));
        var c = check("k").check();
        assertThat(c.ok()).isTrue();
        assertThat(c.left()).isEqualTo("481");
        assertThat(api.last().path()).isEqualTo("/sports");   // free: no credits used
    }

    @Test
    void aRefusedKeySaysWhyInTheApisWords() {
        api.answer("/sports", 401, "{\"message\":\"API key is not valid\"}");
        var c = check("bad").check();
        assertThat(c.ok()).isFalse();
        assertThat(c.message()).isEqualTo("API key is not valid");
    }

    @Test
    void noKeyIsAFailedCheckNotACrash() {
        var c = check("").check();
        assertThat(c.ok()).isFalse();
        assertThat(c.message()).contains("Settings");
        assertThat(api.requests).isEmpty();
    }
}
