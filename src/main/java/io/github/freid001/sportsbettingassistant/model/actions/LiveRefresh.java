package io.github.freid001.sportsbettingassistant.model.actions;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.endpoint.StepByStep;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/**
 * One live refresh of a game followed: its competition's scores and its stats, 2 calls, and 1 more with Live
 * Commentary on. Step by step: Steward learns what it really costs under each setting.
 */
@StewardApi("goal-api")
@StepByStep
public record LiveRefresh(boolean commentary) implements StewardAction {

    /** A game is watched from just before kick-off to the final whistle: about 2 hours. */
    static final int MATCH_MINUTES = 120;

    @Override
    public long cost() {
        return commentary ? 3 : 2;
    }

    /** The settings a live refresh's cost depends on, as Steward learns them, e.g. "every 2 min, commentary, 1 game". */
    public static String settings(int refreshMinutes, boolean commentary, int games) {
        return "every " + refreshMinutes + " min" + (commentary ? ", commentary" : "") + ", " + games
                + (games == 1 ? " game" : " games");
    }

    /** How many refreshes a whole match takes at this rate. */
    public static long perMatch(int refreshMinutes) {
        return refreshMinutes <= 0 ? 0 : (MATCH_MINUTES + refreshMinutes - 1) / refreshMinutes;
    }
}
