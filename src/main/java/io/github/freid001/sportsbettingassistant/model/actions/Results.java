package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Refresh Matches: results, tables and top scorers. 1 call a page. */
@Spends("goal-api")
@Cost(1)
public record Results() implements StewardAction {
}
