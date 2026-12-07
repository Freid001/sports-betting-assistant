package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.odds.Quota;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;

/** The odds parts' credits left: Steward's count when there is one (it reads every answer), else the last answer's. */
class OddsCreditsTest {

    @Test
    void withStewardItsCountIsTheOne() {
        var clients = new StaticListableBeanFactory().getBeanProvider(OddsApiClient.class);
        Steward steward = new Steward(List.of(new OddsApiAllowance(clients)), new MemoryAllowanceStore());
        OddsCredits credits = new OddsCredits();
        credits.useSteward(steward);

        steward.said(OddsApiAllowance.NAME, 300L, 500L, null);
        credits.remember(new Quota(999L, null, null));                // an answer's own number: Steward's wins
        assertThat(credits.remaining()).isEqualTo(300);
        assertThat(credits.resetsAt()).isNotNull();                    // the 1st of next month, from Steward
    }

    @Test
    void withoutStewardTheLastAnswerSays() {
        OddsCredits credits = new OddsCredits();
        assertThat(credits.known()).isFalse();
        credits.remember(new Quota(481L, 19L, 0));
        assertThat(credits.remaining()).isEqualTo(481);
        assertThat(credits.resetsAt()).isNull();
    }
}
