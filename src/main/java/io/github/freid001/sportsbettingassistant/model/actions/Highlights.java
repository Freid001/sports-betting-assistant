package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Look for Highlights: 1 call. */
@Spends("goal-api")
@Cost(1)
public record Highlights() implements Action {
}
