package io.github.freid001.sportsbettingassistant.support;

import java.util.List;

import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.core.env.Environment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsCalls;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** The odds service as the app has it: its client on the fake server, guarded by Steward (in memory, 500 credits). */
public final class OddsCache {

    private OddsCache() {
    }

    /** A Steward for The Odds API alone, counting in memory. */
    public static Steward steward() {
        return new Steward(List.of(new OddsApiAllowance(new StaticListableBeanFactory().getBeanProvider(OddsApiClient.class))),
                new MemoryAllowanceStore());
    }

    public static OddsCacheService of(FakeServer api, Store store, Environment env) {
        return of(api, store, env, steward());
    }

    public static OddsCacheService of(FakeServer api, Store store, Environment env, Steward steward) {
        OddsApiClient client = new OddsApiClient("k", api.url(), steward);
        OddsEndpoints calls = new io.github.clockworkcastle.steward.Endpoints(steward, java.util.Map.of())
                .register(OddsEndpoints.class, new OddsCalls(client));        // as the app has it: through Steward
        return new OddsCacheService(new TheOddsApiOdds(client, calls), store, env, steward);
    }
}
