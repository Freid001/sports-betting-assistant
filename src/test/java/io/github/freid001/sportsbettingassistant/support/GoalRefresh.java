package io.github.freid001.sportsbettingassistant.support;

import java.util.Map;

import io.github.clockworkcastle.steward.Endpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.RefreshLists;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalCalls;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/** Refresh Matches' endpoints as the app has them: GoalCalls on this client, registered with Steward, saving through GoalStats. */
public final class GoalRefresh {

    private GoalRefresh() {
    }

    public static Endpoints endpoints(Steward steward, GoalApiClient client, GoalStats goal, OddsCacheService odds) {
        Endpoints endpoints = new Endpoints(steward, Map.of("refreshLists", new RefreshLists(odds), "goalStats", goal));
        endpoints.register(GoalEndpoints.class, new GoalCalls(client));
        return endpoints;
    }
}
