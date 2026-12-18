package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.AtMost;

/** Refresh Matches: a team's squad and season stats; as many as fit. 1 call each. */
@Spends("goal-api")
@Cost(1)
@AtMost
public record Squads() implements StewardAction {
}
