package io.github.freid001.sportsbettingassistant.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.steward.Action;

/** The app's work that spends calls, declared to Steward as beans: the template's offers find them by name. */
@Configuration(proxyBeanMethods = false)
public class BettingActionBeans {
    @Bean Action teamsAction() { return BettingActions.TEAMS; }
    @Bean Action fixturesAction() { return BettingActions.FIXTURES; }
    @Bean Action resultsAction() { return BettingActions.RESULTS; }
    @Bean Action squadsAction() { return BettingActions.SQUADS; }
    @Bean Action historyAction() { return BettingActions.HISTORY; }
    @Bean Action postMatchAction() { return BettingActions.POST_MATCH; }
    @Bean Action highlightsAction() { return BettingActions.HIGHLIGHTS; }
    @Bean Action oddsAction() { return BettingActions.ODDS_REFRESH; }
    @Bean Action extraMarketsAction() { return BettingActions.EXTRA_MARKETS; }
    @Bean Action betWindowAction() { return BettingActions.BET_WINDOW; }
    @Bean Action liveOddsTestAction() { return BettingActions.LIVE_ODDS_TEST; }
}
