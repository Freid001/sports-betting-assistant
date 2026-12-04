package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.Allowance;
import io.github.clockworkcastle.steward.Headers;

/**
 * GOAL API's allowance, kept by Steward: 1,000 calls a day, 50 kept spare, counted from its X-RateLimit headers.
 * Optional work (Refresh Matches' history) stops at 20% left.
 */
@Component
public class GoalApiAllowance implements Allowance {

    /** Its name: the same as its API key's. */
    public static final String NAME = "goal-api";

    public String resource() { return NAME; }
    public String label() { return "GOAL API"; }
    public long limit() { return 1000; }
    public Period period() { return Period.DAY; }
    public long reserve() { return 50; }
    public double optionalFloor() { return 0.2; }
    public Headers headers() { return Headers.X_RATELIMIT; }
}
