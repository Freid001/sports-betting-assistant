package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Post-Match's running commentary: 1 call. */
@Spends("goal-api")
@Cost(1)
public record PostMatchCommentary() implements StewardAction {
}
