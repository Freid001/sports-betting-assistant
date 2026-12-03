package io.github.freid001.sportsbettingassistant.model.odds;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

import org.junit.jupiter.api.Test;

/** Our odds records keep their promises: decimal odds above 1, kick-offs in ISO-8601 UTC. */
class OddsRecordsTest {

    @Test
    void aPriceIsDecimalOddsAboveOne() {
        assertThat(new Price("Arsenal", null, null, 1.8).price()).isEqualTo(1.8);
        for (double bad : new double[] {1.0, 0.5, 0, -2, Double.NaN}) {
            assertThatThrownBy(() -> new Price("Arsenal", null, null, bad)).isInstanceOf(IllegalArgumentException.class);
        }
        assertThatThrownBy(() -> new Price(" ", null, null, 2.0)).isInstanceOf(IllegalArgumentException.class);
        assertThat(Price.valid(1.01)).isTrue();
        assertThat(Price.valid(1.0)).isFalse();
        assertThat(Price.valid(null)).isFalse();
    }

    @Test
    void aKickOffIsIsoUtc() {
        assertThat(new Match("e1", "soccer_epl", "EPL", "2026-11-21T15:00:00Z", "A", "B", null).kickoffAt())
                .isEqualTo("2026-11-21T15:00:00Z");
        assertThat(new Match("e1", "soccer_epl", null, "2026-11-21T15:00:00.000Z", "A", "B", null).kickoffAt())
                .isEqualTo("2026-11-21T15:00:00Z");
        assertThat(new Match("e1", "soccer_epl", null, null, "A", "B", null).kickoffAt()).isNull();   // listed, time not known
        assertThatThrownBy(() -> new Match("e1", "soccer_epl", null, "21/11/2026 15:00", "A", "B", null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Match("", "soccer_epl", null, null, "A", "B", null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aMatchSaysWhichMarketsCameBackWithPrices() {
        Match m = new Match("e1", "soccer_epl", null, null, "A", "B", List.of(new Bookmaker("skybet", "Sky Bet", List.of(
                new Market("h2h", null, List.of(new Price("A", null, null, 2.0))),
                new Market("btts", null, List.of())))));
        assertThat(m.pricedMarkets()).containsExactly("h2h");
        assertThat(m.bookmakers().get(0).markets()).hasSize(2);
    }

    @Test
    void idsThatCouldChangeAUrlAreRefused() {
        assertThat(OddsIds.safe("soccer_epl")).isEqualTo("soccer_epl");
        for (String bad : new String[] {"../x", "a/b", "x?apiKey=1", "", null}) {
            assertThatThrownBy(() -> OddsIds.safe(bad)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void aRefusalSaysWhetherAskingAgainCouldHelp() {
        assertThat(new OddsRefused(429, "slow down").stopsEverything()).isTrue();
        assertThat(new OddsRefused(401, "bad key").stopsEverything()).isTrue();
        assertThat(new OddsRefused(404, "Event not found").stopsEverything()).isFalse();
        assertThat(new OddsRefused(404, "Event not found")).hasMessageContaining("404: Event not found")
                .isInstanceOf(IllegalStateException.class);
    }
}
