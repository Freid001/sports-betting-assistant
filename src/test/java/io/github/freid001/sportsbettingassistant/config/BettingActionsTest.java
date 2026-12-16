package io.github.freid001.sportsbettingassistant.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.clockworkcastle.steward.Actions;
import io.github.clockworkcastle.steward.Action;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;

/** The app's work that spends calls, declared to Steward (costs-from-steward): exact costs, its priorities. */
class BettingActionsTest {

    @Test
    void eachPieceOfWorkIsAnActionWithItsExactCostAndPriority() {
        Map<String, Action> byName = new java.util.LinkedHashMap<>();
        BettingActions.DECLARED.forEach(a -> byName.put(a.name(), a));
        assertThat(byName.keySet()).containsExactly("teams", "fixtures", "results", "squads", "history", "post-match",
                "highlights", "odds", "extra markets", "bet window", "live odds test");
        byName.values().forEach(a -> assertThat(a.estimatedCost().perUnit()).as(a.name() + ": 1 call or credit a unit").isEqualTo(1));
        assertThat(byName.get("history").priority()).isEqualTo(Priority.OPTIONAL);
        assertThat(byName.get("bet window").priority()).isEqualTo(Priority.ESSENTIAL);
        assertThat(byName.get("squads").upTo()).as("as many as fit").isTrue();
        assertThat(byName.get("extra markets").upTo()).isTrue();
        assertThat(List.of("teams", "fixtures", "results", "squads", "history", "post-match", "highlights"))
                .allSatisfy(n -> assertThat(byName.get(n).resource()).isEqualTo(GoalApiAllowance.NAME));
        assertThat(List.of("odds", "extra markets", "bet window", "live odds test"))
                .allSatisfy(n -> assertThat(byName.get(n).resource()).isEqualTo(OddsApiAllowance.NAME));
    }

    @Test
    void eachIsABean() {
        new org.springframework.boot.test.context.runner.ApplicationContextRunner().withUserConfiguration(BettingActionBeans.class)
                .run(c -> assertThat(c.getBeansOfType(Action.class).values()).containsExactlyInAnyOrderElementsOf(BettingActions.DECLARED));
    }

    @Test
    void stewardsActionsKnowThemAll() {
        Steward steward = new Steward(List.of(), new MemoryAllowanceStore());
        Actions actions = Actions.of(steward, BettingActions.DECLARED, List.of());   // two with one name would fail here
        assertThat(BettingActions.DECLARED).hasSize(11);
        assertThat(actions.all()).hasSize(11);
    }
}
