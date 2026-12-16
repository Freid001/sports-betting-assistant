package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;
import io.github.clockworkcastle.steward.endpoint.UpTo;

/** Refresh Matches: a team's squad and season stats; as many as fit. 1 call each. */
@StewardApi("goal-api")
@Cost(1)
@UpTo
public record Squads() implements StewardAction {
}
