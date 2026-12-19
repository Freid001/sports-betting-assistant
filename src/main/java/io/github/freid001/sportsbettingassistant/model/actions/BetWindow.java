package io.github.freid001.sportsbettingassistant.model.actions;

import static io.github.clockworkcastle.steward.Priority.ESSENTIAL;
import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.RunsAt;

/** A bet window's odds: a credit per ticked market; essential, so it may spend the credits kept spare. */
@Spends("odds-api")
@Cost(1)
@RunsAt(ESSENTIAL)
public record BetWindow(@CostEach String markets) implements StewardAction {
}
