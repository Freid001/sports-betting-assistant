package io.github.freid001.sportsbettingassistant.config;

import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.Cost;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;

/**
 * The app's work that Steward learns the real cost of. A live refresh (every game followed, each due refresh) is
 * repeated and steady, so its average is a good guide; Refresh Matches and Refresh Odds already work out exact costs
 * from what's saved, which change from run to run, so they keep their own estimates.
 */
public final class BettingActions {

    /** One live refresh: about 2 calls per game followed (its competition's scores, its stats). */
    public static final Action LIVE_REFRESH = Action.of(GoalApiAllowance.NAME, "live refresh", Cost.each(2)).stepByStep();
    /** The same with Live Commentary on: 1 more call per game. Learnt apart, as its settings name says "commentary". */
    public static final Action LIVE_REFRESH_COMMENTARY = Action.of(GoalApiAllowance.NAME, "live refresh", Cost.each(3)).stepByStep();

    /** A game is watched from just before kick-off to the final whistle: about 2 hours. */
    static final int MATCH_MINUTES = 120;

    private BettingActions() {
    }

    /** A live refresh's action under these settings. */
    public static Action liveRefresh(boolean commentary) {
        return commentary ? LIVE_REFRESH_COMMENTARY : LIVE_REFRESH;
    }

    /** The settings a live refresh's cost depends on, as Steward learns them, e.g. "every 2 min, commentary, 1 game". */
    public static String liveSettings(int refreshMinutes, boolean commentary, int games) {
        return "every " + refreshMinutes + " min" + (commentary ? ", commentary" : "") + ", " + games
                + (games == 1 ? " game" : " games");
    }

    /** How many refreshes a whole match takes at this rate. */
    public static long refreshesPerMatch(int refreshMinutes) {
        return refreshMinutes <= 0 ? 0 : (MATCH_MINUTES + refreshMinutes - 1) / refreshMinutes;
    }
}
