package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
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
 * games have none). Also one game at a time ({@link #one}). LiveService runs both as the post-match action.
 */
final class LivePostMatch {

    private static final Logger log = LoggerFactory.getLogger(LivePostMatch.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final LiveFixtures fixturesPart;
    private final Map<String, String> leagues;
    private final GameRepository games;
    private final LiveState kept;
    private final LiveRefresher refresher;
    private final LiveTimeline timeline;
    private final Runnable save;

    LivePostMatch(LiveFixtures fixturesPart, Map<String, String> leagues, GameRepository games, LiveState kept,
                  LiveRefresher refresher, LiveTimeline timeline, Runnable save) {
        this.fixturesPart = fixturesPart;
        this.leagues = leagues;
        this.games = games;
        this.kept = kept;
        this.refresher = refresher;
        this.timeline = timeline;
        this.save = save;
    }

    /**
     * One game, even a finished one (LiveService.replay, under its lock): found in its day's games unless Refresh Matches
     * saved it as finished, then its stats as HT and FT points; events: its goals, cards and subs; withCommentary: its
     * commentary (already off when Live Commentary is). The game is ticked. Returns its GOAL API fixture id.
     */
    String one(String eventId, boolean events, boolean withCommentary) {
        long game = fixturesPart.gameOf(eventId);
        String tournament = fixturesPart.tournamentOf(game);
        Map<String, Object> g = games.get(game).orElseThrow();
        String date = LocalDate.ofInstant(GoalData.instant(g.get("kickoffAt")), UK).toString();
        String known = games.sourceId(game, GameRepository.GOAL).orElse(null);
        if (known != null && !kept.fixtures.containsKey(known) && "FINISHED".equals(g.get("status")) && g.get("homeGoals") != null) {
            fixturesPart.put(fixturesPart.savedFixture(known, game, g, tournament, date));   // no look-up: the game as Refresh Matches saved it
        }
        String id = fixturesPart.fixtureOf(game);
        if (id == null) {
            fixturesPart.loadDay(tournament, leagues.get(tournament), date);
            id = fixturesPart.fixtureOf(game);
        }
        if (id == null) {
            throw new IllegalArgumentException("Couldn't find this game on " + date + " in GOAL API.");
        }
        refresher.loadStats(id, kept.fixtures.get(id));
        kept.tracked.add(id);
        if (events || withCommentary) {
            if (timeline.refreshOfficial(id, events ? new LinkedHashSet<>(LiveTimeline.PARTS) : new LinkedHashSet<>(), withCommentary)) {
                kept.lastOfficial.put(id, Instant.now());
            }
        }
        save.run();
        return id;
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
                    log.warn("GOAL API games for {} on {} failed: {}", tournament, date, Failures.forLog(e));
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
                log.warn("GOAL API stats for {} failed: {}", name, Failures.forLog(e));
                missing.add(name);
            }
        }
        save.run();
        return new LiveAnswers.PostMatchDone(loaded, skipped, missing, calls);
    }
}
