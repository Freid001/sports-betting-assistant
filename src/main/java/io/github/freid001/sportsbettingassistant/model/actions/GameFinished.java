package io.github.freid001.sportsbettingassistant.model.actions;

import java.util.List;

import io.github.clockworkcastle.steward.StewardAction;

/**
 * A game has finished (or its result is still to come): its competition's results, table and top scorers, and both
 * teams' squads, go stale (Steward matches these fields to the endpoints' parameters by name). Free: GameEnds
 * publishes it from the saved fixtures. {@code team} holds both teams, as our team ids.
 */
public record GameFinished(String league, long game, List<Long> team) implements StewardAction {
}
