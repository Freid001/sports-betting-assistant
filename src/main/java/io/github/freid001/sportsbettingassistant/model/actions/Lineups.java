package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Fetch Line-Ups on a match page: 1 call. */
@Spends("goal-api")
@Cost(1)
public record Lineups() implements StewardAction {
}
