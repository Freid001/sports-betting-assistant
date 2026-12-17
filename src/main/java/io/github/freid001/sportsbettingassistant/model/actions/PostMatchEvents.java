package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Post-Match's goals, cards and subs: 3 calls (who scored, who was booked, who came on). */
@StewardApi("goal-api")
@Cost(3)
public record PostMatchEvents() implements StewardAction {
}
