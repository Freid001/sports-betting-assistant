package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.support.TempStore;

/** odds spec, "Odds calls are Steward endpoints": what each call costs before it's made, and that it's counted. */
class OddsEndpointsTest {

    @TempDir
    Path tmp;
    FakeServer api;
    Steward steward;
    StewardEndpoints endpoints;
    OddsEndpoints calls;
    Store store;

    @BeforeEach
    void open() {
        api = new FakeServer();
        steward = new Steward(List.of(new OddsApiAllowance(new StaticListableBeanFactory().getBeanProvider(OddsApiClient.class))),
                new MemoryAllowanceStore());
        OddsCache.Wired wired = OddsCache.wired(api, store = TempStore.in(tmp), new MockEnvironment(), steward);   // as the app has it, with its savers
        endpoints = wired.endpoints();
        calls = wired.calls();
    }

    @AfterEach
    void close() {
        api.close();
        store.close();
    }

    @Test
    void matchOddsCostACreditPerMarket() {
        assertThat(steward.plan().add(endpoints.calls(OddsEndpoints::sports)).estimate().cost()).as("the sports: free").isZero();
        api.answer("/sports/soccer_epl/odds", 200, "[]", Map.of("x-requests-last", "2", "x-requests-remaining", "478"));
        calls.odds("soccer_epl", "h2h,totals", "skybet", 30);
        assertThat(api.last().query()).contains("markets=h2h,totals").contains("bookmakers=skybet");
        assertThat(steward.balance(OddsApiAllowance.NAME).remaining()).as("counted from the headers").isEqualTo(478);
        assertThat(api.count("/sports/soccer_epl/odds")).isEqualTo(1);
    }
}
