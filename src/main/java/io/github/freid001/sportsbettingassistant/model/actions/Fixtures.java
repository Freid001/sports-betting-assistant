package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Refresh Matches: a competition's fixtures. 1 call each. */
@StewardApi("goal-api")
@Cost(1)
public record Fixtures() implements StewardAction {
}
