package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Test: Fetch Live Odds: a credit per market. */
@Spends("odds-api")
@Cost(1)
public record LiveOddsTest() implements StewardAction {
}
