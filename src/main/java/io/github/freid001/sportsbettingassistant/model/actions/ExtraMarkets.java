package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.StewardApi;
import io.github.clockworkcastle.steward.endpoint.UpTo;

/** Refresh Markets: a credit per extra market per game; as many as fit. */
@StewardApi("odds-api")
@Cost(1)
@UpTo
public record ExtraMarkets(@CostEach String markets) implements StewardAction {
}
