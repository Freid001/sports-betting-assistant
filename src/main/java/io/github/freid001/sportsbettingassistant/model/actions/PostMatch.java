package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Post-Match Analysis: 1 call per feed ticked. */
@StewardApi("goal-api")
@Cost(1)
public record PostMatch() implements StewardAction {
}
