package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.OddsApiProperties;
import io.github.freid001.sportsbettingassistant.support.FakeServer;

/** The Odds API's credits: caught up through the free /sports call, then counted from each answer's headers. */
class OddsApiAllowanceTest {

    private final FakeServer api = new FakeServer();

    @AfterEach
    void stop() {
        api.close();
    }

    @Test
    void creditsComeFromItsFreeSportsCallAndEachAnswer() {
        OddsApiClient forUsage = new OddsApiClient("k", api.url());
        var clients = new StaticListableBeanFactory(Map.of("odds", forUsage)).getBeanProvider(OddsApiClient.class);
        Steward steward = new Steward(List.of(new OddsApiAllowance(clients)), new MemoryAllowanceStore());
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "481", "x-requests-used", "19"));

        steward.hooks().catchUp(OddsApiAllowance.NAME);                                      // as at start-up: the free call
        assertThat(steward.balance(OddsApiAllowance.NAME).remaining()).isEqualTo(481);
        assertThat(steward.balance(OddsApiAllowance.NAME).limit()).isEqualTo(500);

        OddsApiClient odds = new OddsApiClient("k", api.url(), steward);
        api.answer("/sports/soccer_epl/odds", 200, "[]", Map.of("x-requests-remaining", "479", "x-requests-last", "2"));
        odds.get("/sports/soccer_epl/odds", Map.of());
        assertThat(steward.balance(OddsApiAllowance.NAME).remaining()).isEqualTo(479);
        assertThat(steward.balance(OddsApiAllowance.NAME).spent()).isEqualTo(2);         // what the call really cost
    }

    @Test
    void eachAnswersUsedAndLeftGiveTheMonthsLimit() {
        var clients = new StaticListableBeanFactory(Map.of()).getBeanProvider(OddsApiClient.class);
        Steward steward = new Steward(List.of(new OddsApiAllowance(clients)), new MemoryAllowanceStore());
        OddsApiClient odds = new OddsApiClient("k", api.url(), steward);
        api.answer("/sports/soccer_epl/odds", 200, "[]",
                Map.of("x-requests-remaining", "481", "x-requests-used", "19", "x-requests-last", "2"));
        odds.get("/sports/soccer_epl/odds", Map.of());
        assertThat(steward.balance(OddsApiAllowance.NAME).remaining()).isEqualTo(481);
        assertThat(steward.balance(OddsApiAllowance.NAME).limit()).isEqualTo(500);   // 481 left + 19 used
    }

    @Test
    void outOfCreditsStopsEveryCallFromItsHeadersButABadKeyDoesntBlockTheMonth() {
        var clients = new StaticListableBeanFactory(Map.of()).getBeanProvider(OddsApiClient.class);
        Steward steward = new Steward(List.of(new OddsApiAllowance(clients)), new MemoryAllowanceStore());
        OddsApiClient odds = new OddsApiClient("k", api.url(), steward);
        // a bad key: refused, no credit headers: nothing is blocked (fixing the key works at once)
        api.answer("/sports/soccer_epl/odds", 401, "{\"message\":\"API key is not valid\",\"error_code\":\"INVALID_KEY\"}");
        try {
            odds.get("/sports/soccer_epl/odds", Map.of());
        } catch (RuntimeException refused) {
            // (how the client reports a refusal doesn't matter here)
        }
        assertThat(steward.available(OddsApiAllowance.NAME, Priority.ESSENTIAL)).as("bad key: not blocked").isPositive();
        // out of credits: its headers say 0 left, so nothing more goes, not even a bet window
        api.answer("/sports/soccer_epl/events", 401, "{\"error_code\":\"OUT_OF_USAGE_CREDITS\"}",
                Map.of("x-requests-remaining", "0", "x-requests-used", "500", "x-requests-last", "0"));
        try {
            odds.get("/sports/soccer_epl/events", Map.of());
        } catch (RuntimeException refused) {
            // as above
        }
        assertThat(steward.balance(OddsApiAllowance.NAME).remaining()).isZero();
        assertThat(steward.available(OddsApiAllowance.NAME, Priority.ESSENTIAL)).as("out of credits").isZero();
    }

    @Test
    void withoutAKeyNothingIsAsked() {
        var clients = new StaticListableBeanFactory(Map.of("odds", new OddsApiClient("", api.url())))
                .getBeanProvider(OddsApiClient.class);
        assertThat(new OddsApiAllowance(clients).usage()).isNull();
        assertThat(api.requests).isEmpty();
    }

    @Test
    void thePlansCreditsAndTheBetWindowsReserveAreSettings() {   // odds-api.monthly-credits, odds-api.reserve-credits
        var none = new StaticListableBeanFactory().getBeanProvider(OddsApiClient.class);
        var upgraded = new OddsApiAllowance(none, OddsApiProperties.from(new MockEnvironment()
                .withProperty("odds-api.monthly-credits", "20000").withProperty("odds-api.reserve-credits", "200")));
        assertThat(upgraded.limit()).isEqualTo(20000);
        assertThat(upgraded.reserve()).isEqualTo(200);
        var free = new OddsApiAllowance(none, OddsApiProperties.from(new MockEnvironment()));
        assertThat(free.limit()).isEqualTo(500);
        assertThat(free.reserve()).isEqualTo(20);
    }
}
