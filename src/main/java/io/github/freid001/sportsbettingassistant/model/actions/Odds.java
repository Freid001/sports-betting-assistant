package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Refresh Odds: a credit per market per competition with games. */
@StewardApi("odds-api")
@Cost(1)
public record Odds(@CostEach String markets) implements StewardAction {
}
