package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Fetch Line-Ups on a match page: 1 call. */
@StewardApi("goal-api")
@Cost(1)
public record Lineups() implements StewardAction {
}
