package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import io.github.freid001.sportsbettingassistant.service.LiveService;

/**
 * When Live Stats saves a timeline point of a followed game (30', HT, 60', 80'), fetch the picked bookmaker's in-play
 * prices once and save them under that point, so the match page shows that point's odds and verdicts later at no cost.
 * 1 Odds API credit per market ticked in Settings at each point (4 points a game: 30', HT, 60', 80'). Nothing needs
 * saving first: a game with no Odds API id yet is found in The Odds API's events list (free) at its first window.
 */
@Component
public class LiveOddsAtPoints {

    private static final Logger log = LoggerFactory.getLogger(LiveOddsAtPoints.class);

    private final OddsCacheService odds;
    private final SettingsService settings;   // Live Odds: On (at each bet window) or Off; null: no Settings (tests)
    private final Executor tasks;             // the retries wait a minute at a time: Spring's task executor (virtual threads)

    @Autowired
    public LiveOddsAtPoints(OddsCacheService odds, SettingsService settings, @Qualifier("applicationTaskExecutor") Executor tasks) {
        this.odds = odds;
        this.settings = settings;
        this.tasks = tasks;
    }

    /** Tests: no Settings (the usual markets at every point), retries on a virtual thread. */
    public LiveOddsAtPoints(OddsCacheService odds) {
        this(odds, null, Thread::startVirtualThread);
    }

    @EventListener
    public void onPoint(LiveService.PointSaved p) {
        if (settings != null && (!settings.oddsOn() || !settings.liveOdds() || !settings.betWindows().contains(p.point()))) {
            return;   // switched off, or not one of the bet windows picked in Settings: no credits spent
        }
        tasks.execute(() -> fetchWithRetries(p, RETRIES, RETRY_EVERY));   // not inside the Live Stats refresh (it holds its lock)
    }

    /** Bookmakers suspend their in-play markets for a minute or two (after a goal, a card, VAR): try again a few times. */
    static final int RETRIES = 4;
    static final Duration RETRY_EVERY = Duration.ofMinutes(1);

    /**
     * Fetches a point's prices; if none came back (suspended markets, an error), tries again every minute, up to
     * {@code retries} more times. A try that gets nothing costs nothing. Stops if Live Odds is switched off, or the
     * game isn't in the saved odds.
     */
    boolean fetchWithRetries(LiveService.PointSaved p, int retries, Duration every) {
        for (int i = 0; ; i++) {
            if (fetch(p)) {
                return true;
            }
            // no point trying again: The Odds API doesn't list the game (looked for in fetch), so nothing to fetch
            if (i >= retries || (settings != null && !settings.liveOdds()) || marketsFor(p) != null && marketsFor(p).isEmpty()
                    || odds.findEvent(p.gameId()).isEmpty()) {
                return false;
            }
            log.info("Live odds at {} for {} v {}: none yet, trying again in {}s ({} of {}).", p.point(), p.home(), p.away(),
                    every.toSeconds(), i + 1, retries);
            try {
                Thread.sleep(every);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
    }

    /**
     * What to fetch at a point: exactly what's ticked in Settings' Odds card: the match result (h2h) if Home / Draw /
     * Away is ticked, plus every ticked extra market. Null (the usual match result, goals and BTTS) without Settings.
     */
    List<String> marketsFor(LiveService.PointSaved p) {
        if (settings == null) {
            return null;
        }
        SettingsService.RefreshOptions opts = settings.refreshOptions();
        List<String> out = new ArrayList<>();
        if (opts.matchResult()) {
            out.add("h2h");
        }
        // the extra markets only with Extra Markets On (Off: just the match result)
        if (!"off".equals(opts.scope())) {
            List<String> ticked = opts.markets();
            out.addAll(ticked);
            // in-play, bookmakers often drop the full set of goal lines but keep the main one: ask for that too
            if (ticked.contains("alternate_totals")) {
                out.add("totals");
            }
        }
        return out;
    }

    /** Fetches and saves the prices for one point; returns true if it did (nothing ticked: nothing fetched). */
    boolean fetch(LiveService.PointSaved p) {
        List<String> markets = marketsFor(p);
        if (markets != null && markets.isEmpty()) {
            log.info("Live odds at {} skipped: nothing ticked in Settings.", p.point());
            return false;
        }
        try {
            var event = odds.findOrListEvent(p.gameId());   // Refresh Odds not run for it: looked up (free)
            if (event.isEmpty()) {
                log.info("Live odds at {} skipped: The Odds API doesn't list {} v {}.", p.point(), p.home(), p.away());
                return false;
            }
            odds.refreshLive(event.get().sport(), event.get().id(), odds.bookmaker(), p.point(), marketsFor(p));
            return true;
        } catch (RuntimeException e) {
            log.warn("Live odds at {} for {} v {} failed: {}", p.point(), p.home(), p.away(), Failures.forLog(e));
            return false;
        }
    }
}
