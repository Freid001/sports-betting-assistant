package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.model.odds.Price;
import io.github.freid001.sportsbettingassistant.support.FakeServer;

/** The Odds API's answers (saved examples, from a fake server) come back as our records. */
class TheOddsApiOddsTest {

    /** An answer as The Odds API gives it (v4, decimal odds, ISO times). */
    static final String EVENT = "{\"id\":\"e1\",\"sport_key\":\"soccer_epl\",\"sport_title\":\"EPL\","
            + "\"commence_time\":\"2026-11-21T15:00:00Z\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":["
            + "{\"key\":\"skybet\",\"title\":\"Sky Bet\",\"last_update\":\"2026-11-21T14:00:00Z\",\"markets\":["
            + "{\"key\":\"h2h\",\"last_update\":\"2026-11-21T14:02:11Z\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8},"
            + "{\"name\":\"Chelsea\",\"price\":4.5},{\"name\":\"Draw\",\"price\":3.6},{\"name\":\"Suspended\",\"price\":1.0}]},"
            + "{\"key\":\"totals\",\"outcomes\":[{\"name\":\"Over\",\"price\":1.9,\"point\":2.5}]},"
            + "{\"key\":\"player_goal_scorer_anytime\",\"outcomes\":[{\"name\":\"Yes\",\"description\":\"Bukayo Saka\",\"price\":\"2.75\"}]}]}]}";

    FakeServer api;
    TheOddsApiOdds odds;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        odds = new TheOddsApiOdds(new OddsApiClient("k", api.url()));
    }

    @AfterEach
    void stop() {
        api.close();
    }

    @Test
    void anEventBecomesOurMatchWithItsBookmakersMarketsAndPrices() {
        Match m = TheOddsApiOdds.matches("[" + EVENT + "]", "soccer_x").get(0);
        assertThat(m.id()).isEqualTo("e1");
        assertThat(m.sportKey()).isEqualTo("soccer_epl");   // the answer's own key wins
        assertThat(m.competitionName()).isEqualTo("EPL");
        assertThat(m.kickoffAt()).isEqualTo("2026-11-21T15:00:00Z");
        assertThat(m.homeName()).isEqualTo("Arsenal");
        assertThat(m.awayName()).isEqualTo("Chelsea");
        var sky = m.bookmakers().get(0);
        assertThat(sky.key()).isEqualTo("skybet");
        assertThat(sky.title()).isEqualTo("Sky Bet");
        assertThat(sky.markets()).extracting(x -> x.key()).containsExactly("h2h", "totals", "player_goal_scorer_anytime");
        assertThat(sky.markets().get(0).updatedAt()).isEqualTo("2026-11-21T14:02:11Z");
        assertThat(sky.markets().get(0).prices()).extracting(Price::name).containsExactly("Arsenal", "Chelsea", "Draw");   // 1.0 left out
        assertThat(sky.markets().get(1).prices().get(0)).isEqualTo(new Price("Over", null, 2.5, 1.9));
        assertThat(sky.markets().get(2).prices().get(0)).isEqualTo(new Price("Yes", "Bukayo Saka", null, 2.75));
    }

    @Test
    void theCallsAskForDecimalOddsAndReadTheQuotaHeaders() {
        api.answer("/sports/soccer_epl/odds", 200, "[" + EVENT + "]",
                Map.of("x-requests-last", "2", "x-requests-remaining", "478", "x-requests-used", "22"));
        var answer = odds.matchOdds("soccer_epl", List.of("h2h", "totals"), List.of("skybet"),
                Instant.parse("2026-11-20T00:00:00Z"), Instant.parse("2026-12-20T00:00:00Z"));
        assertThat(answer.value()).hasSize(1);
        assertThat(answer.quota().remaining()).isEqualTo(478L);
        assertThat(answer.quota().used()).isEqualTo(22L);
        assertThat(answer.quota().cost()).isEqualTo(2);
        assertThat(api.last().query()).contains("markets=h2h,totals").contains("bookmakers=skybet").contains("oddsFormat=decimal")
                .contains("commenceTimeFrom=2026-11-20T00:00:00Z");

        api.answer("/sports", 200, "[{\"key\":\"soccer_epl\"},{\"key\":\"tennis_atp\"}]");
        assertThat(odds.activeSports().value()).containsExactly("soccer_epl", "tennis_atp");
        assertThat(odds.activeSports().quota().cost()).isZero();   // not said: 0
    }

    @Test
    void oneMatchsAnswerKeepsItsIdEvenIfTheAnswerLeavesItOut() {
        api.answer("/sports/soccer_epl/events/e7/odds", 200, "{\"bookmakers\":[]}");
        assertThat(odds.eventOdds("soccer_epl", "e7", List.of("btts"), "skybet").value().id()).isEqualTo("e7");
        api.answer("/sports/soccer_epl/events/e8/odds", 200, "");
        assertThat(odds.eventOdds("soccer_epl", "e8", List.of("btts"), "skybet").value().bookmakers()).isEmpty();
    }

    @Test
    void aRefusalComesBackAsOddsRefusedWithTheApisMessage() {
        api.answer("/sports/soccer_epl/events/e1/odds", 429, "{\"message\":\"Usage quota has been reached\"}");
        assertThatThrownBy(() -> odds.eventOdds("soccer_epl", "e1", List.of("h2h"), "skybet")).isInstanceOf(OddsRefused.class)
                .hasMessageContaining("429").hasMessageContaining("Usage quota")
                .satisfies(e -> assertThat(((OddsRefused) e).stopsEverything()).isTrue());
        TheOddsApiOdds noKey = new TheOddsApiOdds(new OddsApiClient("", api.url()));
        assertThat(noKey.ready()).isFalse();
        assertThatThrownBy(noKey::quota).isInstanceOf(OddsRefused.class).hasMessageContaining("503").hasMessageContaining("Settings");
        assertThatThrownBy(() -> odds.eventOdds("../x", "e1", List.of("h2h"), "skybet")).isInstanceOf(IllegalArgumentException.class);
    }
}
