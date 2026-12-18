package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.AtMost;

/** Refresh Markets: a credit per extra market per game; as many as fit. */
@Spends("odds-api")
@Cost(1)
@AtMost
public record ExtraMarkets(@CostEach String markets) implements StewardAction {
}
