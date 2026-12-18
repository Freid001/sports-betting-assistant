package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.StewardAllowance;
import io.github.clockworkcastle.steward.Headers;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;

/**
 * GOAL API's allowance, kept by Steward: 1,000 calls a day, {@code goal-api.reserve-calls} (50) kept spare for live
 * games and bet windows, counted from its X-RateLimit headers.
 * Optional work (Refresh Matches' history) stops at 20% left.
 */
@Component
public class GoalApiAllowance implements StewardAllowance {

    /** Its name: the same as its API key's. */
    public static final String NAME = "goal-api";

    private final long reserve;

    /** With the default reserve (50), for tests. */
    public GoalApiAllowance() {
        this(50);
    }

    @Autowired
    public GoalApiAllowance(GoalApiProperties props) {
        this(props.reserveCalls());
    }

    public GoalApiAllowance(long reserve) {
        this.reserve = reserve;
    }

    public String resource() { return NAME; }
    public String label() { return "GOAL API"; }
    public long limit() { return 1000; }
    public Period period() { return Period.DAY; }
    public long reserve() { return reserve; }
    public double optionalFloor() { return 0.2; }
    public Headers headers() { return Headers.X_RATELIMIT; }
}
