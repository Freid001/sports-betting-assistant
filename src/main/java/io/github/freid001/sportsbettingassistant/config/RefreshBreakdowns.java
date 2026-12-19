package io.github.freid001.sportsbettingassistant.config;

import java.util.function.BooleanSupplier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.model.actions.Fixtures;
import io.github.freid001.sportsbettingassistant.model.actions.LiveRefresh;
import io.github.freid001.sportsbettingassistant.model.actions.Results;
import io.github.freid001.sportsbettingassistant.model.actions.History;
import io.github.freid001.sportsbettingassistant.model.actions.Squads;
import io.github.freid001.sportsbettingassistant.model.actions.Teams;
import io.github.freid001.sportsbettingassistant.service.OddsPlan;
import io.github.freid001.sportsbettingassistant.service.SettingsService;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;

/**
 * What Settings' rows open (/api/allowances/actions/squads/calls): Refresh Matches' four parts as Steward's calls lists
 * of GoalEndpoints, in the app's words (@Describe, ApiCallNames), each due or not and why; and the Odds API's.
 * No calls.
 */
@Configuration(proxyBeanMethods = false)
public class RefreshBreakdowns {

    /** One Refresh Matches part's calls: teams, fixtures, results (with tables and top scorers), squads or history. */
    public static Calls of(String part, StewardEndpoints endpoints) {
        Class<? extends StewardAction> action = switch (part) {
            case "teams" -> Teams.class;
            case "fixtures" -> Fixtures.class;
            case "results" -> Results.class;
            case "squads" -> Squads.class;
            case "history" -> History.class;
            default -> throw new IllegalArgumentException("No Refresh Matches part named " + part);
        };
        return Calls.of(action, () -> switch (part) {
            case "teams" -> endpoints.calls(GoalEndpoints::teams).calls();
            case "fixtures" -> endpoints.calls(GoalEndpoints::fixtures).calls();
            case "squads" -> endpoints.calls(GoalEndpoints::squad).calls();
            case "history" -> endpoints.calls(GoalEndpoints::history).calls();
            default -> byCompetition(endpoints.calls(GoalEndpoints::results).calls(), endpoints.calls(GoalEndpoints::table).calls(),
                    endpoints.calls(GoalEndpoints::scorers).calls());
        });
    }

    /** Results, tables and top scorers, a competition at a time (in the order its results are listed), as a refresh makes them. */
    @SafeVarargs
    private static List<Calls.Entry> byCompetition(List<Calls.Entry>... lists) {
        List<Calls.Entry> all = new ArrayList<>();
        List<String> order = new ArrayList<>();
        for (List<Calls.Entry> list : lists) {
            all.addAll(list);
            list.stream().map(Calls.Entry::group).filter(g -> !order.contains(g)).forEach(order::add);
        }
        all.sort(Comparator.comparingInt(c -> order.indexOf(c.group())));   // stable: results, table, scorers within each
        return all;
    }

    @Bean Calls teamsBreakdown(StewardEndpoints e) { return of("teams", e); }
    @Bean Calls fixturesBreakdown(StewardEndpoints e) { return of("fixtures", e); }
    @Bean Calls resultsBreakdown(StewardEndpoints e) { return of("results", e); }
    @Bean Calls squadsBreakdown(StewardEndpoints e) { return of("squads", e); }
    @Bean Calls historyBreakdown(StewardEndpoints e) { return of("history", e); }

    /**
     * One data refresh of a followed game (Settings' "per data refresh" row): the day's scores in its league, its match
     * stats and, with Live Commentary on, its running commentary; a call each. (The scores call is shared by the games of
     * one league on one day.)
     */
    public static Calls liveRefresh(BooleanSupplier commentary) {
        return Calls.of(LiveRefresh.class, () -> {
            List<Calls.Entry> out = new ArrayList<>(List.of(
                    new Calls.Entry("Scores", "the day's games in its league: score, minute, status", null, true, null, 1L),
                    new Calls.Entry("Match stats", "shots, possession, cards and the rest, for the stats and the model", null, true, null, 1L)));
            if (commentary.getAsBoolean()) {
                out.add(new Calls.Entry("Running commentary", "what's happening, for the live text and goal alerts", null, true, null, 1L));
            }
            return out;
        });
    }

    @Bean Calls liveRefreshBreakdown(SettingsService settings) { return liveRefresh(settings::liveCommentary); }

    // The Odds API's rows: Refresh Odds' match result and extra markets, and a bet window (essential)
    @Bean Calls oddsBreakdown(OddsPlan o) { return o.matchResultCalls(); }
    @Bean Calls extraMarketsBreakdown(OddsPlan o) { return o.extraMarketsCalls(); }
    @Bean Calls betWindowBreakdown(OddsPlan o) { return o.betWindowCalls(); }
}
