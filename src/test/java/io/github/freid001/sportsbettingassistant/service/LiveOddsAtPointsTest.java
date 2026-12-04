package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.service.LiveService;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** The in-play odds fetched at a bet window (30', HT, 60', 80'). */
class LiveOddsAtPointsTest {

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    LiveOddsAtPoints points;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        MockEnvironment env = new MockEnvironment().withProperty("football.tournaments[0]", "epl");
        points = new LiveOddsAtPoints(new OddsCacheService(new TheOddsApiOdds(new OddsApiClient("k", api.url())), store, env));
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void aGameWithNoSavedOddsIsSkippedAtOnceWithoutRetrying() {
        // Refresh Odds never run for this game: there's nothing to fetch, so no waiting a minute and trying 4 more times
        var p = new LiveService.PointSaved("g-not-saved", "HT", "2026-11-29T16:30:00Z", "Arsenal", "Manchester City");
        long start = System.nanoTime();
        boolean got = points.fetchWithRetries(p, 4, Duration.ofSeconds(2));
        long ms = (System.nanoTime() - start) / 1_000_000;
        assertThat(got).isFalse();
        assertThat(ms).as("no retries (each would wait 2 seconds)").isLessThan(1500);
    }
}
