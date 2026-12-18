package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.steward.StewardAction;
import io.github.freid001.sportsbettingassistant.model.actions.GameFinished;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.TempStore;

/** stats spec, "A game's end makes its data due": GameEnds publishes GameFinished and NewSeason from the saved fixtures. */
class GameEndsTest {

    @TempDir
    Path tmp;
    Store store;
    Moving clock = new Moving(Instant.parse("2026-12-13T17:30:00Z"));
    List<StewardAction> published = new ArrayList<>();
    GameEnds ends;

    static final class Moving extends Clock {
        Instant now;
        Moving(Instant now) { this.now = now; }
        public ZoneId getZone() { return ZoneOffset.UTC; }
        public Clock withZone(ZoneId zone) { return this; }
        public Instant instant() { return now; }
    }

    @BeforeEach
    void open() {
        store = TempStore.in(tmp);
        Steward steward = new Steward(List.of(), new MemoryAllowanceStore()) {
            @Override
            public void publish(StewardAction action) {
                published.add(action);
            }
        };
        FootballRepository tables = new FootballRepository(store);
        ends = new GameEnds(steward, tables, store, new RefreshLists(null, tables,
                new io.github.freid001.sportsbettingassistant.config.StatsProperties(true, false, null)), clock);
    }

    @AfterEach
    void close() {
        store.close();
    }

    void game(long id, String competition, String kickoff, String status) {
        Db.update(store, "INSERT INTO games (id, competition, kickoff_at, home_team_id, away_team_id, status) VALUES (?, ?, ?, ?, ?, ?)",
                id, competition, kickoff, 57L, 61L, status);
    }

    @Test
    void theFirstCheckPublishesNothing() {
        game(1, "PL", "2026-12-13T15:00:00Z", "FINISHED");
        ends.check();
        assertThat(published).isEmpty();
    }

    @Test
    void aGameThatKickedOffTwoHoursAgoHasFinished() {
        ends.check();                                                         // 17:30: the last check
        game(1, "PL", "2026-12-13T16:00:00Z", "SCHEDULED");                   // Arsenal v Chelsea, 16:00
        game(2, "ELC", "2026-12-13T19:00:00Z", "SCHEDULED");                  // not yet
        clock.now = Instant.parse("2026-12-13T18:30:00Z");
        ends.check();
        assertThat(published).containsExactly(new GameFinished("PL", 1, List.of(57L, 61L)));
        published.clear();
        clock.now = Instant.parse("2026-12-13T19:00:00Z");
        Db.update(store, "UPDATE games SET status = 'FINISHED' WHERE id = 1");
        ends.check();
        assertThat(published).as("once: its result is saved").isEmpty();
    }

    @Test
    void aRecentGameWithoutAResultIsAskedAboutAgain() {
        ends.check();
        game(1, "PL", "2026-12-12T15:00:00Z", "SCHEDULED");                   // yesterday, still no result
        clock.now = clock.now.plusSeconds(3600);
        ends.check();
        clock.now = clock.now.plusSeconds(3600);
        ends.check();
        assertThat(published).containsExactly(new GameFinished("PL", 1, List.of(57L, 61L)), new GameFinished("PL", 1, List.of(57L, 61L)));
    }

    @Test
    void firstOfJulyStartsANewSeasonOnce() {
        clock.now = Instant.parse("2027-06-30T12:00:00Z");
        ends.check();
        clock.now = Instant.parse("2027-07-01T09:00:00Z");
        ends.check();
        clock.now = Instant.parse("2027-07-02T09:00:00Z");
        ends.check();
        assertThat(published).containsExactly(new NewSeason());
    }
}
