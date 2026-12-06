package io.github.freid001.sportsbettingassistant.config;

import java.util.List;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import io.github.clockworkcastle.quartermaster.model.ActionBreakdown;
import io.github.freid001.sportsbettingassistant.service.StatsRefreshService;

/**
 * Refresh Matches' four parts' calls for the template's breakdowns (call-breakdown): what Settings' GOAL API rows open
 * (/api/allowances/breakdown?action=squads). From the refresh's own plan, so they're the calls it makes. No calls.
 */
@Configuration(proxyBeanMethods = false)
public class RefreshBreakdowns {

    public static ActionBreakdown of(String part, StatsRefreshService refresh) {
        return new ActionBreakdown() {
            @Override public String action() { return part; }
            @Override public List<Call> calls() { return refresh.breakdown(part); }
        };
    }

    @Bean ActionBreakdown teamsBreakdown(StatsRefreshService r) { return of("teams", r); }
    @Bean ActionBreakdown fixturesBreakdown(StatsRefreshService r) { return of("fixtures", r); }
    @Bean ActionBreakdown resultsBreakdown(StatsRefreshService r) { return of("results", r); }
    @Bean ActionBreakdown squadsBreakdown(StatsRefreshService r) { return of("squads", r); }
}
