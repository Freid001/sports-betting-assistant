package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.Endpoints;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;

/**
 * Once, when the app first starts on Steward's endpoints (steward-endpoints): when each Refresh Matches call was last
 * made, as the app's own markers say, carried into Steward's fetch log, so the first refresh doesn't fetch everything
 * again; and GameEnds starts from the oldest of them, so games finished since still make their data due. No calls.
 */
@Component
public class FetchLogCarryOver {

    static final String DONE = "steward-carried-over";
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final Endpoints endpoints;
    private final RefreshLists lists;
    private final FootballRepository tables;
    private final Store store;

    public FetchLogCarryOver(Endpoints endpoints, RefreshLists lists, FootballRepository tables, Store store) {
        this.endpoints = endpoints;
        this.lists = lists;
        this.tables = tables;
        this.store = store;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onStart() {
        run();
    }

    /** Carries the markers over, once (a second run does nothing). */
    public void run() {
        if (store.refreshedAt(DONE).isPresent()) {
            return;
        }
        Instant season = GoalStats.seasonStart(LocalDate.now(UK));
        List<Instant> seen = new ArrayList<>();
        List<String> codes = new ArrayList<>(lists.competitions());
        lists.resultsLeagues().stream().filter(c -> !codes.contains(c)).forEach(codes::add);
        for (String code : codes) {
            at("teams/" + code).filter(t -> !t.isBefore(season))                    // last season's list: due anyway
                    .ifPresent(t -> endpoints.fetched(GoalEndpoints::teams, code, t));
            at("matches/" + code + "/SCHEDULED").ifPresent(t -> endpoints.fetched(GoalEndpoints::fixtures, code, t));
            at("matches/" + code + "/FINISHED").ifPresent(t -> {
                endpoints.fetched(GoalEndpoints::results, code, 1, t);
                endpoints.fetched(GoalEndpoints::table, code, t);
                seen.add(t);
            });
            at("scorers/" + code).ifPresent(t -> endpoints.fetched(GoalEndpoints::scorers, code, t));
        }
        for (long team : lists.teamsPlayingSoon()) {
            tables.squadSavedAt(team).ifPresent(t -> {
                endpoints.fetched(GoalEndpoints::squad, team, t);
                seen.add(t);
            });
        }
        Optional<Instant> checked = store.refreshedAt(GameEnds.CHECKED);           // games finished since: due
        seen.stream().min(Instant::compareTo).filter(t -> checked.isEmpty() || t.isBefore(checked.get()))
                .ifPresent(t -> store.markRefreshed(GameEnds.CHECKED, t));
        store.markRefreshed(DONE, Instant.now());
    }

    private Optional<Instant> at(String marker) {
        return store.refreshedAt(marker);
    }
}
