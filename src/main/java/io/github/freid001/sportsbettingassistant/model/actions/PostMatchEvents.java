package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;

/** Post-Match's goals, cards and subs: 3 calls (who scored, who was booked, who came on). */
@Spends("goal-api")
@Cost(3)
public record PostMatchEvents() implements StewardAction {
}
