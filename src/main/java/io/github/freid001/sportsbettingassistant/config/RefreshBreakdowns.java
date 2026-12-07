package io.github.freid001.sportsbettingassistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.Calls;
import io.github.freid001.sportsbettingassistant.service.OddsBreakdowns;
import io.github.freid001.sportsbettingassistant.service.StatsRefreshService;

/**
 * Refresh Matches' four parts' and the Odds API's calls as Steward breakdowns (call-breakdown): what Settings' GOAL API rows open
 * (/api/allowances/breakdown?action=squads, and /actuator/steward/goal-api/squads when exposed). From the refresh's own
 * plan, so they're the calls it makes, each with why it isn't due when it isn't. No calls.
 */
@Configuration(proxyBeanMethods = false)
public class RefreshBreakdowns {

    /** The breakdown of one Refresh Matches part (teams, fixtures, results, squads). */
    public static Calls of(String part, StatsRefreshService refresh) {
        Action action = BettingActions.DECLARED.stream().filter(a -> a.name().equals(part)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No action named " + part));
        return Calls.of(action, () -> refresh.breakdown(part));
    }

    @Bean Calls teamsBreakdown(StatsRefreshService r) { return of("teams", r); }
    @Bean Calls fixturesBreakdown(StatsRefreshService r) { return of("fixtures", r); }
    @Bean Calls resultsBreakdown(StatsRefreshService r) { return of("results", r); }
    @Bean Calls squadsBreakdown(StatsRefreshService r) { return of("squads", r); }

    // The Odds API's rows: Refresh Odds' match result and extra markets, and a bet window (essential)
    @Bean Calls oddsBreakdown(OddsBreakdowns o) { return Calls.of(BettingActions.ODDS_REFRESH, o::matchResult); }
    @Bean Calls extraMarketsBreakdown(OddsBreakdowns o) { return Calls.of(BettingActions.EXTRA_MARKETS, o::extraMarkets); }
    @Bean Calls betWindowBreakdown(OddsBreakdowns o) { return Calls.of(BettingActions.BET_WINDOW, o::betWindow); }
}
