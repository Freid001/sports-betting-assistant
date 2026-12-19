package io.github.freid001.sportsbettingassistant.service;

import java.util.function.Supplier;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.actions.LiveRefresh;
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
        return LiveRefresh.settings(live.refreshMinutes(), live.commentaryOn(), games);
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
        long refresh = s.estimate(new LiveRefresh(live.commentaryOn()).times(1, settings(1))).likely();
        long each = refresh * LiveRefresh.perMatch(live.refreshMinutes());
        long left = s.available(GoalApiAllowance.NAME, Priority.NORMAL);
        return new LiveAnswers.MatchCost(each, left, each <= 0 ? Long.MAX_VALUE : left / each, refresh);
    }

    /** Refuses (a 503 saying why) following this many more games when a whole match doesn't fit today. */
    void checkFits(long adding) {
        LiveAnswers.MatchCost cost = adding > 0 ? matchCost() : null;
        if (cost != null && cost.more() < adding) {
            throw new IllegalStateException("A full match needs about " + cost.each() + " GOAL API calls, " + cost.left()
                    + " left today");
        }
    }

    /**
     * GOAL API work the person started, run as its Steward action: Steward holds its cost, refuses it when it doesn't
     * fit, and learns what it really cost under these settings (what was asked, so the pop-ups' price isn't mixed up
     * with it). Without Steward (tests), it just runs.
     */
    <T> T run(StewardAction action, long units, String settings, Supplier<T> work) {
        Steward s = steward;
        return s == null ? work.get() : s.run(action.times(units, settings), work).result();
    }
}
