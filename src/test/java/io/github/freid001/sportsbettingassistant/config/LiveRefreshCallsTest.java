package io.github.freid001.sportsbettingassistant.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.clockworkcastle.steward.Calls;
import io.github.freid001.sportsbettingassistant.model.actions.LiveRefresh;

/** Settings' "per data refresh" row opens the calls one refresh of a followed game makes: 3 with commentary, 2 without. */
class LiveRefreshCallsTest {

    @Test
    void oneRefreshIsScoresStatsAndCommentaryWhenOn() {
        Calls on = RefreshBreakdowns.liveRefresh(() -> true);
        assertThat(on.action().name()).isEqualTo("live-refresh");
        assertThat(on.calls()).extracting(Calls.Entry::label).containsExactly("Scores", "Match stats", "Running commentary");
        assertThat(on.calls()).allSatisfy(c -> assertThat(c.cost()).isEqualTo(1L));
        assertThat((long) on.calls().size()).as("the action's own price").isEqualTo(new LiveRefresh(true).cost());
        Calls off = RefreshBreakdowns.liveRefresh(() -> false);
        assertThat(off.calls()).extracting(Calls.Entry::label).containsExactly("Scores", "Match stats");
        assertThat((long) off.calls().size()).isEqualTo(new LiveRefresh(false).cost());
    }
}
