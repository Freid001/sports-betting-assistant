package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;

import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.odds.Quota;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;

/**
 * Odds credits left this month: Steward's count when there is one (it reads every answer), else the provider's last
 * answer (-1 until one has said: tests). Shared by the odds parts.
 */
final class OddsCredits {

    private volatile long left = -1;
    private volatile Steward steward;

    void useSteward(Steward steward) {
        this.steward = steward;
    }

    /** When the credits start again, as Steward knows it (null: no Steward). */
    Instant resetsAt() {
        Steward s = steward;
        return s == null ? null : s.balance(OddsApiAllowance.NAME).resetsAt();
    }

    /** Notes the credits remaining from an answer's quota (if it says). */
    void remember(Quota quota) {
        if (quota != null && quota.remaining() != null) {
            left = quota.remaining();
        }
    }

    long remaining() {
        Steward s = steward;
        return s == null ? left : s.balance(OddsApiAllowance.NAME).remaining();
    }

    boolean known() {
        return remaining() >= 0;
    }

    boolean none() {
        return remaining() == 0;
    }
}
