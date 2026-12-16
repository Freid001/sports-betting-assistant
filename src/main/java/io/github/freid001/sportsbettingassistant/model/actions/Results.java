package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Refresh Matches: results, tables and top scorers. 1 call a page. */
@StewardApi("goal-api")
@Cost(1)
public record Results() implements StewardAction {
}
