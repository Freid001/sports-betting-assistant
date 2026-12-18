package io.github.freid001.sportsbettingassistant.support;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

/** A clock a test moves by hand (Steward's and the app's "now"). */
public final class MovingClock extends Clock {
    public Instant now;

    public MovingClock(Instant now) { this.now = now; }

    public void forward(Duration by) { now = now.plus(by); }

    public ZoneId getZone() { return ZoneOffset.UTC; }

    public Clock withZone(ZoneId zone) { return this; }

    public Instant instant() { return now; }
}
