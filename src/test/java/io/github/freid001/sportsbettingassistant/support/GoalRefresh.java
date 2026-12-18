package io.github.freid001.sportsbettingassistant.support;

import org.springframework.jdbc.core.simple.JdbcClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalSavers;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.clockworkcastle.quartermaster.repository.Store;
import java.util.Map;

import org.springframework.core.env.Environment;

import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.StatsProperties;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.RefreshLists;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalCalls;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStaleness;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/** Refresh Matches' endpoints as the app has them: GoalCalls on this client, registered with Steward, saving through GoalStats. */
public final class GoalRefresh {

    private GoalRefresh() {
    }

    /** The app's lists, from these settings (league scorers as given). */
    public static RefreshLists lists(OddsCacheService odds, FootballRepository tables, Environment env, boolean leagueScorers) {
        return new RefreshLists(odds, tables, StatsProperties.from(env).withLeagueScorers(leagueScorers));
    }

    public static StewardEndpoints endpoints(Steward steward, GoalApiClient client, GoalStats goal, RefreshLists lists, FootballRepository tables,
                                             Store store) {
        StewardEndpoints endpoints = new StewardEndpoints(steward, lists.forEach());
        endpoints.use(new GoalStats.ResultsDone(goal));
        endpoints.use(new GoalStats.ResultsPages(goal));
        endpoints.use(new GoalStaleness(tables));
        endpoints.use(new GoalStats.HistoryDone(goal), new GoalStats.HistoryPages(tables), new GoalSavers.HeadToHead(goal, tables));
        MediaRepository media = new MediaRepository(JdbcClient.create(store.dataSource()));
        GameRepository games = new GameRepository(store);
        endpoints.use(new GoalSavers.Lineups(media, games), new GoalSavers.Highlights(media, games));
        endpoints.useNames(new io.github.freid001.sportsbettingassistant.config.ApiCallNames(tables));
        endpoints.register(GoalEndpoints.class, new GoalCalls(client, tables, goal));
        return endpoints;
    }
}
