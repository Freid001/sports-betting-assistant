package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Test: Fetch Live Odds: a credit per market. */
@StewardApi("odds-api")
@Cost(1)
public record LiveOddsTest() implements StewardAction {
}
