package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Look for Highlights: 1 call. */
@StewardApi("goal-api")
@Cost(1)
public record Highlights() implements StewardAction {
}
