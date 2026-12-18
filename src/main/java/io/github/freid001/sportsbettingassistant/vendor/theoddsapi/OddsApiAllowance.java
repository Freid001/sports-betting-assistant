package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import java.util.Map;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.StewardAllowance;
import io.github.clockworkcastle.steward.Headers;

/**
 * The Odds API's allowance, kept by Steward: 500 credits a month, 20 kept for bet windows (essential work), counted
 * from what its answers say is left and what each call cost. Caught up at start-up through the free /sports call.
 */
@Component
public class OddsApiAllowance implements StewardAllowance {

    /** Its name: the same as its API key's. */
    public static final String NAME = "odds-api";

    private final ObjectProvider<OddsApiClient> client;   // looked up when asked (the client is itself guarded by Steward)

    public OddsApiAllowance(ObjectProvider<OddsApiClient> client) {
        this.client = client;
    }

    public String resource() { return NAME; }
    public String label() { return "The Odds API"; }
    public String unit() { return "credits"; }
    public long limit() { return 500; }
    public Period period() { return Period.MONTH; }
    public long reserve() { return 20; }
    public double optionalFloor() { return 0.2; }
    public Headers headers() {
        return Headers.remaining("x-requests-remaining").withUsed("x-requests-used").withCost("x-requests-last");
    }
    // (no usedUp rule: The Odds API doesn't say which status means out of credits, and a bad key may answer 401 too;
    // an out-of-credits answer carries x-requests-remaining: 0, which stops every call on its own)

    /** The credits left and used, from the free /sports call (null: no key yet, or it didn't say). */
    @Override
    public Count usage() {
        OddsApiClient odds = client.getIfAvailable();
        if (odds == null || !odds.hasKey()) {
            return null;
        }
        ResponseEntity<String> sports = odds.get("/sports", Map.of());   // free
        Long left = number(sports.getHeaders().getFirst("x-requests-remaining"));
        Long used = number(sports.getHeaders().getFirst("x-requests-used"));
        return left == null ? null : new Count(left, used == null ? null : left + used, null);
    }

    private static Long number(String v) {
        try {
            return v == null || v.isBlank() ? null : Long.valueOf(v.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
