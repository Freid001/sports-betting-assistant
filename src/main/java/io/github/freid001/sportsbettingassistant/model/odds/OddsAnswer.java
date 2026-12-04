package io.github.freid001.sportsbettingassistant.model.odds;

/** What an odds provider answered, with the allowance as it stands after the call. */
public record OddsAnswer<T>(T value, Quota quota) {
}
