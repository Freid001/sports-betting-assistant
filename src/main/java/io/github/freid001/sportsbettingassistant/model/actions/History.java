package io.github.freid001.sportsbettingassistant.model.actions;

import static io.github.clockworkcastle.steward.Priority.OPTIONAL;
import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.RunsAt;
import io.github.clockworkcastle.steward.endpoint.AtMost;

/** Refresh Matches: last season's results; optional, so it stops at 20% of the day left. 1 call a page. */
@Spends("goal-api")
@Cost(1)
@AtMost
@RunsAt(OPTIONAL)
public record History() implements StewardAction {
}
