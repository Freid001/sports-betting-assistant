package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Refresh Matches: a competition's teams list (once a season). 1 call each. */
@StewardApi("goal-api")
@Cost(1)
public record Teams() implements StewardAction {
}
