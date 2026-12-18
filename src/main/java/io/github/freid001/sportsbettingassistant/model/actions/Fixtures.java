package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Refresh Matches: a competition's fixtures. 1 call each. */
@Spends("goal-api")
@Cost(1)
public record Fixtures() implements Action {
}
