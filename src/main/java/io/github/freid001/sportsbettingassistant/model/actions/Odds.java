package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;

/** Refresh Odds: a credit per market per competition with games. */
@Spends("odds-api")
@Cost(1)
public record Odds(@CostEach String markets) implements StewardAction {
}
