package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import io.github.freid001.sportsbettingassistant.model.odds.OddsIds;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;

class OddsNamesTest {

    @Test
    void safeIdAcceptsSportKeysAndEventIds() {
        assertThat(OddsIds.safe("soccer_epl")).isEqualTo("soccer_epl");
        assertThat(OddsIds.safe("e912304de2b2ce35b473ce2ecd3d1502")).isEqualTo("e912304de2b2ce35b473ce2ecd3d1502");
    }

    @Test
    void safeIdRejectsAnythingThatCouldChangeTheUrl() {
        for (String bad : new String[] {"../odds", "a/b", "x?apiKey=1", "", " ", null}) {
            assertThatThrownBy(() -> OddsIds.safe(bad)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void footballNamesDropTheApisSoccerPrefix() {
        assertThat(OddsCacheService.footballName("soccer_uefa_champs_league")).isEqualTo("uefa_champs_league");
        assertThat(OddsCacheService.footballName("epl")).isEqualTo("epl");
    }
}
