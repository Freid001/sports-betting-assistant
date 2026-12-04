package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** Which capabilities have a provider, and whether it's ready: no calls made. */
class CapabilitiesControllerTest {

    @Test
    void oddsComeFromTheOddsApiAndAreReadyOnceItsKeyIsSaved() {
        var ready = new CapabilitiesController(new TheOddsApiOdds(new OddsApiClient("k", "http://127.0.0.1:9")));
        assertThat(ready.capabilities().data().items()).containsExactly(new CapabilitiesController.Capability("odds", "The Odds API", true));
        var noKey = new CapabilitiesController(new TheOddsApiOdds(new OddsApiClient("", "http://127.0.0.1:9")));
        assertThat(noKey.capabilities().data().items().get(0).ready()).isFalse();
    }
}
