package io.github.freid001.sportsbettingassistant.model.odds;

/** An odds provider's allowance after a call: credits left and used this month, and what the call cost (null: not said). */
public record Quota(Long remaining, Long used, Integer lastCost) {

    public static final Quota UNKNOWN = new Quota(null, null, null);

    /** What the call cost, 0 if the provider didn't say. */
    public int cost() {
        return lastCost == null ? 0 : lastCost;
    }
}
