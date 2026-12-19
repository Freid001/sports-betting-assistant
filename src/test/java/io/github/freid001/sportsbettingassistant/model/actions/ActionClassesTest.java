package io.github.freid001.sportsbettingassistant.model.actions;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import io.github.clockworkcastle.steward.StewardAction;
import io.github.clockworkcastle.steward.StewardActions;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.steward.ActionInfo;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;

/** actions-as-classes: each piece of work is a class, with the name, API, cost, priority and "up to" it had as a value. */
class ActionClassesTest {

    static final List<StewardAction> COSTED = List.of(new Teams(), new Fixtures(), new Results(), new Squads(), new History(),
            new PostMatch(false, false, false), new Highlights(), new Odds("h2h"), new ExtraMarkets("btts"), new BetWindow("h2h"), new LiveOddsTest());

    private static Map<String, ActionInfo> byName() {
        Map<String, ActionInfo> out = new LinkedHashMap<>();
        COSTED.forEach(a -> { ActionInfo x = a.times(1).action(); out.put(x.name(), x); });
        return out;
    }

    @Test
    void eachHasItsNameApiCostAndPriority() {
        Map<String, ActionInfo> byName = byName();
        assertThat(byName.keySet()).containsExactly("teams", "fixtures", "results", "squads", "history", "post-match",
                "highlights", "odds", "extra-markets", "bet-window", "live-odds-test");
        byName.values().forEach(a -> assertThat(a.estimatedCost().perUnit()).as(a.name() + ": 1 call or credit a unit").isEqualTo(1));
        assertThat(byName.get("history").priority()).isEqualTo(Priority.OPTIONAL);
        assertThat(byName.get("bet-window").priority()).isEqualTo(Priority.ESSENTIAL);
        assertThat(byName.get("squads").upTo()).as("as many as fit").isTrue();
        assertThat(byName.get("extra-markets").upTo()).isTrue();
        assertThat(byName.get("teams").upTo()).isFalse();
        assertThat(List.of("teams", "fixtures", "results", "squads", "history", "post-match", "highlights"))
                .allSatisfy(n -> assertThat(byName.get(n).resource()).isEqualTo(GoalApiAllowance.NAME));
        assertThat(List.of("odds", "extra-markets", "bet-window", "live-odds-test"))
                .allSatisfy(n -> assertThat(byName.get(n).resource()).isEqualTo(OddsApiAllowance.NAME));
    }

    @Test
    void aLiveRefreshCosts2Calls3WithCommentary() {
        assertThat(new LiveRefresh(false).cost()).isEqualTo(2);
        assertThat(new LiveRefresh(true).cost()).isEqualTo(3);
        assertThat(new LiveRefresh(true).times(2, "every 2 min, commentary, 2 games").action().name()).isEqualTo("live-refresh");
        assertThat(LiveRefresh.settings(2, true, 1)).isEqualTo("every 2 min, commentary, 1 game");
        assertThat(LiveRefresh.perMatch(5)).isEqualTo(24);
    }

    @Test
    void stewardKnowsThemByNameWithUnits() {
        Steward steward = new Steward(List.of(new GoalApiAllowance(50)), new MemoryAllowanceStore());
        StewardActions actions = StewardActions.of(steward, List.of(), List.of(Teams.class, Fixtures.class, Results.class,
                Squads.class, History.class, PostMatch.class, PostMatchStats.class, PostMatchEvents.class, PostMatchCommentary.class,
                Highlights.class, Odds.class, ExtraMarkets.class, BetWindow.class,
                LiveOddsTest.class, LiveRefresh.class, GameFinished.class, NewSeason.class));   // two with one name would fail here
        assertThat(actions.all()).hasSize(15);
        assertThat(actions.estimate(StewardActions.Ask.of("squads").units(40)).choices().get(0).text()).startsWith("up to 40 calls");
    }

    @Test
    void theOddsActionsCostACreditPerMarket() {
        assertThat(new Odds("h2h,totals").cost()).isEqualTo(2);
        assertThat(new ExtraMarkets("btts,alternate_totals,corners").cost()).isEqualTo(3);
        assertThat(new BetWindow("h2h,btts,alternate_totals,totals").cost()).isEqualTo(4);
    }

    @Test
    void postMatchCostsItsParts() {
        assertThat(new PostMatch(false, true, true).cost()).as("stats 1, events 3, commentary 1").isEqualTo(5);
        assertThat(new PostMatch(true, false, false).cost()).as("stats with the look-up").isEqualTo(2);
        assertThat(new PostMatchEvents().cost()).isEqualTo(3);
    }
}
