package io.github.freid001.sportsbettingassistant.config;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.Endpoints;
import io.github.freid001.sportsbettingassistant.model.actions.BetWindow;
import io.github.freid001.sportsbettingassistant.model.actions.ExtraMarkets;
import io.github.freid001.sportsbettingassistant.model.actions.Fixtures;
import io.github.freid001.sportsbettingassistant.model.actions.Odds;
import io.github.freid001.sportsbettingassistant.model.actions.Results;
import io.github.freid001.sportsbettingassistant.model.actions.Squads;
import io.github.freid001.sportsbettingassistant.model.actions.Teams;
import io.github.freid001.sportsbettingassistant.service.OddsBreakdowns;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;

/**
 * What Settings' rows open (/api/allowances/actions/squads/calls): Refresh Matches' four parts as Steward's calls lists
 * of GoalEndpoints, in the app's words (@Describe, GoalCallNames), each due or not and why; and the Odds API's.
 * No calls.
 */
@Configuration(proxyBeanMethods = false)
public class RefreshBreakdowns {

    /** One Refresh Matches part's calls: teams, fixtures, results (with tables and top scorers) or squads. */
    public static Calls of(String part, Endpoints endpoints) {
        Class<? extends StewardAction> action = switch (part) {
            case "teams" -> Teams.class;
            case "fixtures" -> Fixtures.class;
            case "results" -> Results.class;
            case "squads" -> Squads.class;
            default -> throw new IllegalArgumentException("No Refresh Matches part named " + part);
        };
        return Calls.of(action, () -> switch (part) {
            case "teams" -> endpoints.calls(GoalEndpoints::teams).calls();
            case "fixtures" -> endpoints.calls(GoalEndpoints::fixtures).calls();
            case "squads" -> endpoints.calls(GoalEndpoints::squad).calls();
            default -> byCompetition(endpoints.calls(GoalEndpoints::results).calls(), endpoints.calls(GoalEndpoints::table).calls(),
                    endpoints.calls(GoalEndpoints::scorers).calls());
        });
    }

    /** Results, tables and top scorers, a competition at a time (in the order its results are listed), as a refresh makes them. */
    @SafeVarargs
    private static List<Calls.Call> byCompetition(List<Calls.Call>... lists) {
        List<Calls.Call> all = new ArrayList<>();
        List<String> order = new ArrayList<>();
        for (List<Calls.Call> list : lists) {
            all.addAll(list);
            list.stream().map(Calls.Call::group).filter(g -> !order.contains(g)).forEach(order::add);
        }
        all.sort(Comparator.comparingInt(c -> order.indexOf(c.group())));   // stable: results, table, scorers within each
        return all;
    }

    @Bean Calls teamsBreakdown(Endpoints e) { return of("teams", e); }
    @Bean Calls fixturesBreakdown(Endpoints e) { return of("fixtures", e); }
    @Bean Calls resultsBreakdown(Endpoints e) { return of("results", e); }
    @Bean Calls squadsBreakdown(Endpoints e) { return of("squads", e); }

    // The Odds API's rows: Refresh Odds' match result and extra markets, and a bet window (essential)
    @Bean Calls oddsBreakdown(OddsBreakdowns o) { return Calls.of(Odds.class, o::matchResult); }
    @Bean Calls extraMarketsBreakdown(OddsBreakdowns o) { return Calls.of(ExtraMarkets.class, o::extraMarkets); }
    @Bean Calls betWindowBreakdown(OddsBreakdowns o) { return Calls.of(BetWindow.class, o::betWindow); }
}
