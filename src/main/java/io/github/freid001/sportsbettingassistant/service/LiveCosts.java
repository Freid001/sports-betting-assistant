package io.github.freid001.sportsbettingassistant.service;

import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.BettingActions;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;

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
     * A whole match, as Steward's room for it (costs-from-steward): its learnt cost of a live refresh for one game under
     * the current settings over the refreshes a match takes; what's left today for normal work; and how many whole
     * matches fit. Null without Steward.
     */
    LiveAnswers.MatchCost matchCost() {
        Steward s = steward;
        if (s == null) {
            return null;
        }
        Steward.Room r = s.room(BettingActions.liveRefresh(live.commentaryOn()),
                BettingActions.refreshesPerMatch(live.refreshMinutes()), settings(1));
        return new LiveAnswers.MatchCost(r.each(), r.available(), r.times());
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
