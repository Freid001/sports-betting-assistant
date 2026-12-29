package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;

import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.support.FakeServer;

/** GOAL API's client guarded by Steward: calls counted from its headers, and refused at the reserve before sending. */
class GoalApiAllowanceTest {

    private final FakeServer api = new FakeServer();

    @AfterEach
    void stop() {
        api.close();
    }

    @Test
    void callsAreCountedFromItsHeadersAndRefusedAtTheReserve() {
        Steward steward = new Steward(List.of(new GoalApiAllowance()), new MemoryAllowanceStore());
        GoalApiClient goal = new GoalApiClient("k", api.url(), steward);
        api.answer("/fixtures/live", 200, "{\"data\":[]}", Map.of("X-RateLimit-Limit", "1000", "X-RateLimit-Remaining", "973"));

        goal.getJson("/fixtures/live", Map.of());
        assertThat(goal.remaining()).isEqualTo(973);                                 // the API's own count, through Steward
        assertThat(goal.usage()).containsEntry("remaining", "973").containsEntry("limit", "1000");

        steward.hooks().said(GoalApiAllowance.NAME, 50L, null, null);                        // only the 50 kept spare left
        assertThatThrownBy(() -> goal.getJson("/fixtures/live", Map.of()))
                .isInstanceOf(Steward.Refused.class).hasMessageContaining("50 kept spare");
        assertThat(api.requests).hasSize(1);                                         // the refused call was never sent
    }

    @Test
    void keepsTheConfiguredReserveSpare() {   // goal-api.reserve-calls: 80
        assertThat(new GoalApiAllowance(new GoalApiProperties(null, 5, 20, 80, 1000, Map.of())).reserve()).isEqualTo(80);
        assertThat(new GoalApiAllowance().reserve()).isEqualTo(50);
    }

    @Test
    void thePlansCallsAreASetting() {   // goal-api.daily-calls: an upgraded plan is a line in application.yaml
        assertThat(new GoalApiAllowance(new GoalApiProperties(null, 5, 20, 50, 7500, Map.of())).limit()).isEqualTo(7500);
        assertThat(new GoalApiAllowance(GoalApiProperties.from(new MockEnvironment())).limit()).as("the free plan").isEqualTo(1000);
    }
}
