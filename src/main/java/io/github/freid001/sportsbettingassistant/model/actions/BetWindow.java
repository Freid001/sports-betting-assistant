package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.Importance;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** A bet window's odds: a credit per ticked market; essential, so it may spend the credits kept spare. */
@StewardApi("odds-api")
@Cost(1)
@Importance(Priority.ESSENTIAL)
public record BetWindow(@CostEach String markets) implements StewardAction {
}
