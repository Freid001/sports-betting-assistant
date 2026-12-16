package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.Importance;
import io.github.clockworkcastle.steward.endpoint.StewardApi;
import io.github.clockworkcastle.steward.endpoint.UpTo;

/** Refresh Matches: last season's results; optional, so it stops at 20% of the day left. 1 call a page. */
@StewardApi("goal-api")
@Cost(1)
@UpTo
@Importance(Priority.OPTIONAL)
public record History() implements StewardAction {
}
