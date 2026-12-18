package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.Action;

/** A new season has started (1 July): every competition's teams list goes stale. Free: GameEnds publishes it. */
public record NewSeason() implements Action {
}
