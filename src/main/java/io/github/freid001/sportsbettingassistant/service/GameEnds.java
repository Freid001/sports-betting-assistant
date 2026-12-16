package io.github.freid001.sportsbettingassistant.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.actions.GameFinished;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/**
 * Tells Steward when saved data went out of date, from the saved fixtures (no calls): a game that kicked off 2 hours
 * or more ago since the last check has finished, and a game of the last 3 days still without a result is asked about
 * again; 1 July starts a new season. Run before each refresh and estimate, so what's due is current.
 */
@Service
public class GameEnds {

    static final String CHECKED = "game-ends";                       // when it last looked (refreshed_at)
    static final Duration GAME_LENGTH = Duration.ofHours(2);          // kick-off to full time, about
    static final Duration RESULT_WAIT = Duration.ofDays(3);           // a result can take GOAL API hours to publish
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final Steward steward;
    private final FootballRepository tables;
    private final Store store;
    private final Clock clock;
    private final RefreshLists lists;

    @Autowired
    public GameEnds(Steward steward, FootballRepository tables, Store store, RefreshLists lists) {
        this(steward, tables, store, lists, Clock.systemUTC());
    }

    GameEnds(Steward steward, FootballRepository tables, Store store, RefreshLists lists, Clock clock) {
        this.steward = steward;
        this.lists = lists;
        this.tables = tables;
        this.store = store;
        this.clock = clock;
    }

    /** Publishes what happened since the last check (the first time: nothing, as nothing was fetched by Steward yet). */
    public void check() {
        Instant now = clock.instant();
        Optional<Instant> last = store.refreshedAt(CHECKED);
        if (last.isPresent()) {
            Instant ended = now.minus(GAME_LENGTH);
            Map<Long, FootballRepository.KickedOff> games = new LinkedHashMap<>();
            tables.kickedOff(last.get().minus(GAME_LENGTH), ended, false).forEach(g -> games.put(g.id(), g));
            tables.kickedOff(now.minus(RESULT_WAIT), ended, true).forEach(g -> games.putIfAbsent(g.id(), g));
            for (FootballRepository.KickedOff g : games.values()) {
                steward.publish(new GameFinished(g.competition(), g.id(), teams(g)));
                for (String other : lists.otherLeagues(List.of(g.competition()))) {   // the leagues its clubs play in
                    steward.publish(new GameFinished(other, g.id(), List.of()));
                }
            }
            Instant season = GoalStats.seasonStart(LocalDate.ofInstant(now, UK));
            if (last.get().isBefore(season) && !now.isBefore(season)) {
                steward.publish(new NewSeason());
            }
        }
        store.markRefreshed(CHECKED, now);
    }

    private static List<Long> teams(FootballRepository.KickedOff g) {
        List<Long> out = new ArrayList<>();
        if (g.homeId() != null) {
            out.add(g.homeId());
        }
        if (g.awayId() != null) {
            out.add(g.awayId());
        }
        return out;
    }
}
