package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.odds.Quota;

/** Odds credits left this month, as of the provider's last answer (-1 until one has said). Shared by the odds parts. */
final class OddsCredits {

    private volatile long left = -1;

    /** Notes the credits left from an answer's quota (if it says). */
    void remember(Quota quota) {
        if (quota != null && quota.remaining() != null) {
            left = quota.remaining();
        }
    }

    long left() {
        return left;
    }

    boolean known() {
        return left >= 0;
    }

    boolean none() {
        return left == 0;
    }
}
