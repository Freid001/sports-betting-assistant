package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/** Post-Match's stats: half time and full time come in 1 call, and 1 more finds the game when its result isn't saved. */
@StewardApi("goal-api")
public record PostMatchStats(boolean lookup) implements StewardAction {

    @Override
    public long cost() {
        return lookup ? 2 : 1;
    }
}
