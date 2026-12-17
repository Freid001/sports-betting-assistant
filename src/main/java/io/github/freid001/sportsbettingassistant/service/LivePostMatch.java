package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;

/**
 * Post-Match for many games at once (Live Stats pop-up): for each competition and day, its games (1 call), then each
 * finished game's stats (1 call) saved as HT and FT points. Games that already have FT are skipped. No odds (finished
 * games have none). LiveService runs it as the post-match action.
 */
final class LivePostMatch {

    private static final Logger log = LoggerFactory.getLogger(LivePostMatch.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final LiveFixtures fixturesPart;
    private final Map<String, String> leagues;
    private final GameRepository games;
    private final LiveState kept;
    private final LiveRefresher refresher;
    private final Runnable save;

    LivePostMatch(LiveFixtures fixturesPart, Map<String, String> leagues, GameRepository games, LiveState kept,
                  LiveRefresher refresher, Runnable save) {
        this.fixturesPart = fixturesPart;
        this.leagues = leagues;
        this.games = games;
        this.kept = kept;
        this.refresher = refresher;
        this.save = save;
    }

    /** list: [{eventId, home, away}] (the names only for the message). Returns {loaded, skipped, missing:[names], calls}. */
    LiveAnswers.PostMatchDone load(List<Map<String, Object>> list) {
        int loaded = 0, skipped = 0, calls = 0;
        List<String> missing = new ArrayList<>();
        Set<String> days = new LinkedHashSet<>();
        for (Map<String, Object> g : list) {
            String name = JsonMaps.text(g.get("home")) + " v " + JsonMaps.text(g.get("away"));
            Optional<Long> game = fixturesPart.gameByAny(JsonMaps.text(g.get("gameId") != null ? g.get("gameId") : g.get("eventId")));
            String tournament = game.map(fixturesPart::tournamentOf).orElse(null);
            String league = tournament == null ? null : leagues.get(tournament);
            Instant ko = game.flatMap(games::get).map(x -> GoalData.instant(x.get("kickoffAt"))).orElse(null);
            if (league == null || ko == null) {
                missing.add(name);
                continue;
            }
            String date = LocalDate.ofInstant(ko, UK).toString();
            if (fixturesPart.fixtureOf(game.get()) == null && days.add(league + "|" + date)) {
                try {
                    calls++;
                    fixturesPart.loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    log.warn("GOAL API games for {} on {} failed: {}", tournament, date, e.getMessage());
                }
            }
            String id = fixturesPart.fixtureOf(game.get());
            if (id == null || !GoalData.isFinished(kept.fixtures.get(id))) {
                missing.add(name);
                continue;
            }
            if (kept.snapshots.getOrDefault(id, Map.of()).containsKey("FT")) {
                skipped++;
                continue;
            }
            try {
                calls++;
                refresher.loadStats(id, kept.fixtures.get(id));
                loaded++;
            } catch (RuntimeException e) {
                log.warn("GOAL API stats for {} failed: {}", name, e.getMessage());
                missing.add(name);
            }
        }
        save.run();
        return new LiveAnswers.PostMatchDone(loaded, skipped, missing, calls);
    }
}
