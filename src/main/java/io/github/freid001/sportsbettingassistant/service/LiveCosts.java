package io.github.freid001.sportsbettingassistant.service;

import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.BettingActions;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;

/**
 * Steward's part in live: each live refresh is learnt under its settings (LiveRefresher), and following a game first
 * checks a whole match fits today. Without Steward (some tests) there's nothing to learn or check.
 */
final class LiveCosts {

    private final LiveService live;
    volatile Steward steward;

    LiveCosts(LiveService live) {
        this.live = live;
    }

    /** The settings a live refresh's cost depends on now, for this many games. */
    String settings(int games) {
        return BettingActions.liveSettings(live.refreshMinutes(), live.commentaryOn(), games);
    }

    /**
     * A whole match, all Steward's numbers: its likely cost of one live refresh for one game under the current settings
     * (learnt from real refreshes once there are 3) times the refreshes a match takes; what's left today for normal
     * work; and how many whole matches fit. (Not room(...): a learnt run is one refresh, so room would price a match as
     * one refresh.) Null without Steward.
     */
    LiveAnswers.MatchCost matchCost() {
        Steward s = steward;
        if (s == null) {
            return null;
        }
        long each = s.likely(BettingActions.liveRefresh(live.commentaryOn()), 1, settings(1))
                * BettingActions.refreshesPerMatch(live.refreshMinutes());
        long left = s.available(GoalApiAllowance.NAME, Priority.NORMAL);
        return new LiveAnswers.MatchCost(each, left, each <= 0 ? Long.MAX_VALUE : left / each);
    }

    /** Refuses (a 503 saying why) following this many more games when a whole match doesn't fit today. */
    void checkFits(long adding) {
        LiveAnswers.MatchCost cost = adding > 0 ? matchCost() : null;
        if (cost != null && cost.more() < adding) {
            throw new IllegalStateException("A full match needs about " + cost.each() + " GOAL API calls, " + cost.left()
                    + " left today");
        }
    }
}
