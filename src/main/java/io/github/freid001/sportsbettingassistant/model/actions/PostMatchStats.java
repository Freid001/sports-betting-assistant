package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Spends;
import io.github.clockworkcastle.steward.StewardAction;

/** Post-Match's stats: half time and full time come in 1 call, and 1 more finds the game when its result isn't saved. */
@Spends("goal-api")
public record PostMatchStats(boolean lookup) implements StewardAction {

    @Override
    public long cost() {
        return lookup ? 2 : 1;
    }
}
