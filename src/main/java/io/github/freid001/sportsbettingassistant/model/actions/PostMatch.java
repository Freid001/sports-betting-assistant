package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/**
 * Post-Match Analysis for a finished game: its stats always ({@code lookup}: 1 more call to find the game when its
 * result isn't saved yet), its goals, cards and subs if asked, its commentary if asked. Its cost is its parts'.
 */
@StewardApi("goal-api")
public record PostMatch(boolean lookup, boolean events, boolean commentary) implements StewardAction {

    @Override
    public long cost() {
        return new PostMatchStats(lookup).cost() + (events ? new PostMatchEvents().cost() : 0)
                + (commentary ? new PostMatchCommentary().cost() : 0);
    }
}
