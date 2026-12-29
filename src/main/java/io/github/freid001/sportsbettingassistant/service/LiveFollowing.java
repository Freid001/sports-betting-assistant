package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;

/**
 * Live Stats' ticks: adding a game (up to max-games), the minute it was picked up at (a bet window it had already
 * passed isn't saved), and games followed before GOAL API lists them, ticked on match day. Used by
 * {@link LiveService} under its lock.
 */
final class LiveFollowing {

    private static final Logger log = LoggerFactory.getLogger(LiveFollowing.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final LiveState kept;
    private final GameRepository games;
    private final LiveFixtures fixturesPart;
    private final Map<String, String> leagues;   // our tournament key -> GOAL API league id
    private final int maxGames;

    LiveFollowing(LiveState kept, GameRepository games, LiveFixtures fixturesPart, Map<String, String> leagues, int maxGames) {
        this.kept = kept;
        this.games = games;
        this.fixturesPart = fixturesPart;
        this.leagues = leagues;
        this.maxGames = maxGames;
    }

    void addTracked(String id) {
        if (kept.tracked.size() < maxGames && kept.tracked.add(id)) {
            pickedUp(id);
        }
    }

    /** Notes the minute a game is picked up at (0 if it hasn't kicked off). */
    void pickedUp(String id) {
        Map<String, Object> f = kept.fixtures.get(id);
        kept.followedFrom.put(id, f == null || !JsonMaps.yes(f.get("live")) ? 0 : matchMinute(f));
    }

    /** The match minute: elapsed (45 at the break), 0 if unknown. */
    static int matchMinute(Map<String, Object> f) {
        if ("HT".equalsIgnoreCase(String.valueOf(f.get("minute")))) {
            return 45;
        }
        try {
            return Integer.parseInt(String.valueOf(f.get("elapsed")).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** Whether a bet window ("30", "HT", "60", "80") was reached while the game was followed (with some grace). */
    boolean followedBy(String id, String point) {
        int window = "HT".equals(point) ? 45 : Integer.parseInt(point);
        return kept.followedFrom.getOrDefault(id, 0) <= window + LiveService.WINDOW_GRACE;
    }

    /**
     * Ticks followed games that are on today (UK): their competition's games for the day are looked up once
     * (1 call each). Followed games more than a day past kick-off are dropped.
     */
    void resolveFollowing(Instant now) {
        kept.following.removeIf(game -> {
            Instant ko = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
            return ko == null || ko.isBefore(now.minus(Duration.ofDays(1)));
        });
        LocalDate today = LocalDate.ofInstant(now, UK);
        for (Long game : new ArrayList<>(kept.following)) {
            Map<String, Object> g = games.get(game).orElse(null);
            String tournament = fixturesPart.tournamentOf(game);
            if (g == null || tournament == null) {
                continue;
            }
            String date = LocalDate.ofInstant(GoalData.instant(g.get("kickoffAt")), UK).toString();
            if (!date.equals(today.toString())) {
                continue;
            }
            String league = leagues.get(tournament);
            if (league != null && kept.lookedUp.add(league + "|" + date)) {
                try {
                    fixturesPart.loadDay(tournament, league, date);
                } catch (RuntimeException e) {
                    kept.lookedUp.remove(league + "|" + date);   // try again at the next refresh
                    log.warn("GOAL API games for followed {} failed: {}", tournament, Failures.forLog(e));
                    continue;
                }
            }
            String id = fixturesPart.fixtureOf(game);
            if (id != null) {
                addTracked(id);
                kept.following.remove(game);
            }
        }
    }
}
