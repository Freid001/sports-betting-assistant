package io.github.freid001.sportsbettingassistant.support;

import io.github.freid001.sportsbettingassistant.service.LiveService;
import org.springframework.beans.factory.ObjectFactory;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.jdbc.core.simple.JdbcClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalSavers;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.clockworkcastle.quartermaster.repository.Store;
import java.util.Map;

import org.springframework.core.env.Environment;

import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.ApiCallNames;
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
        StewardEndpoints endpoints = rules(steward, goal, lists, tables, store);
        endpoints.register(GoalEndpoints.class, new GoalCalls(client, tables, goal));
        return endpoints;
    }

    /** The app's GoalEndpoints on this client and Store, as Steward wraps them (line-ups and highlights saved by GoalSavers). */
    public static GoalEndpoints goal(Steward steward, GoalApiClient client, Store store) {
        return live(steward, client, store).goal();
    }

    /**
     * Live Stats' wiring: Steward's endpoints and the GoalEndpoints they wrap, and where to put the LiveService made
     * on them, which their live answers go back to (GoalSavers.Live), as Spring does in the app.
     */
    public record Live(StewardEndpoints endpoints, GoalEndpoints goal, AtomicReference<LiveService> service) {
    }

    public static Live live(Steward steward, GoalApiClient client, Store store) {
        FootballRepository tables = new FootballRepository(store);
        GoalStats stats = new GoalStats(client, tables, store);
        RefreshLists lists = new RefreshLists(null, tables, new StatsProperties(true, false, null));
        AtomicReference<LiveService> service = new AtomicReference<>();
        StewardEndpoints endpoints = rules(steward, stats, lists, tables, store, service::get);
        return new Live(endpoints, endpoints.register(GoalEndpoints.class, new GoalCalls(client, tables, stats)), service);
    }

    /** Steward's endpoints with every rule class GoalEndpoints names, as Spring Boot finds them in the app. */
    private static StewardEndpoints rules(Steward steward, GoalStats goal, RefreshLists lists, FootballRepository tables, Store store) {
        return rules(steward, goal, lists, tables, store, () -> {
            throw new IllegalStateException("no Live Stats in this test");
        });
    }

    private static StewardEndpoints rules(Steward steward, GoalStats goal, RefreshLists lists, FootballRepository tables, Store store,
                                          ObjectFactory<LiveService> live) {
        StewardEndpoints endpoints = new StewardEndpoints(steward, lists.forEach());
        endpoints.use(new GoalStats.ResultsDone(goal), new GoalStats.ResultsPages(goal));
        endpoints.use(new GoalStaleness(tables, live));                    // Steward's policy (not a named rule)
        endpoints.use(new GoalStats.HistoryDone(goal), new GoalStats.HistoryPages(tables), new GoalSavers.HeadToHead(goal, tables));
        MediaRepository media = new MediaRepository(JdbcClient.create(store.dataSource()));
        GameRepository games = new GameRepository(store);
        endpoints.use(new GoalSavers.Lineups(media, games), new GoalSavers.Highlights(media, games), new GoalSavers.Live(live));
        endpoints.use(new GoalSavers.Teams(goal), new GoalSavers.Fixtures(goal), new GoalSavers.Results(goal), new GoalSavers.Table(goal),
                new GoalSavers.Scorers(goal), new GoalSavers.Squad(goal), new GoalSavers.History(goal));
        endpoints.useNames(new ApiCallNames(tables));
        return endpoints;
    }
}
