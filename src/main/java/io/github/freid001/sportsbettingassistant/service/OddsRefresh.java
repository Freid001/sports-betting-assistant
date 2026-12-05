package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswer;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;

/**
 * Refresh Odds (the match result and the main lines for a whole tournament in one call) and the free list of the
 * matches coming up. Part of {@link OddsCacheService}, which checks the inputs and that odds are on.
 */
final class OddsRefresh {

    /** Markets that come with Refresh Odds (one request per competition). */
    static final List<String> BULK_MARKETS = List.of("h2h", "totals", "spreads");
    /** The matches are listed again at most this often (each list is free, but there's no need to keep asking). */
    static final Duration LIST_EVERY = Duration.ofMinutes(30);

    private final OddsProvider provider;
    private final Store store;
    private final OddsRepository odds;
    private final GameRepository games;
    private final OddsCredits credits;
    private volatile Instant lastListed;

    OddsRefresh(OddsProvider provider, Store store, OddsRepository odds, GameRepository games, OddsCredits credits) {
        this.provider = provider;
        this.store = store;
        this.odds = odds;
        this.games = games;
        this.credits = credits;
    }

    /** Clear Data: the matches are listed again next time. */
    void forgetListed() {
        lastListed = null;
    }

    /** Every tournament that's in season now (free); the others are skipped for nothing. */
    List<OddsAnswers.Refreshed> refreshAll(List<String> tournaments, String markets, String bookmakers, int days) {
        Set<String> active = activeSports();
        List<OddsAnswers.Refreshed> out = new ArrayList<>();
        for (String sport : tournaments) {
            if (!active.contains(sport)) {
                out.add(new OddsAnswers.Refreshed(sport, "inactive", null, 0));
                continue;
            }
            try {
                int cost = refresh(sport, markets, bookmakers, days);
                out.add(new OddsAnswers.Refreshed(sport, "refreshed", odds.eventCount(sport), cost));
            } catch (OddsRefused e) {
                out.add(new OddsAnswers.Refreshed(sport, "error " + e.status(), null, 0));
            }
        }
        return out;
    }

    /** One call for every match in the sport starting within {@code days}; saved. Returns what it cost. */
    int refresh(String sport, String markets, String bookmakers, int days) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        OddsAnswer<List<Match>> answer = provider.matchOdds(sport, List.of(markets.split(",")), List.of(bookmakers.split(",")),
                now, now.plus(days, ChronoUnit.DAYS));
        credits.remember(answer.quota());
        save(sport, now.toString(), days, markets, bookmakers, answer.quota().lastCost(), answer.value());
        return answer.quota().cost();
    }

    /**
     * The matches coming up in each tournament that's in season, within {@code days}: free. Saved without odds; a
     * match no longer listed that has no odds is removed. At most every 30 minutes unless {@code force}.
     */
    List<OddsAnswers.Listed> listMatches(List<String> tournaments, int days, boolean force) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<OddsAnswers.Listed> out = new ArrayList<>();
        if (!force && lastListed != null && lastListed.plus(LIST_EVERY).isAfter(now)) {
            return out;
        }
        lastListed = now;
        Set<String> active = activeSports();
        for (String sport : tournaments) {
            if (!active.contains(sport)) {
                out.add(new OddsAnswers.Listed(sport, "inactive", null));
                continue;
            }
            try {
                List<Match> matches = provider.listMatches(sport, now, now.plus(days, ChronoUnit.DAYS)).value();
                saveListed(sport, matches);
                out.add(new OddsAnswers.Listed(sport, "listed", matches.size()));
            } catch (OddsRefused e) {
                out.add(new OddsAnswers.Listed(sport, "error " + e.status(), null));
            }
        }
        games.linkOddsEvents();   // new matches: each to its game (once)
        return out;
    }

    /**
     * Saves one Refresh Odds of a sport: updates its matches and replaces this refresh's bookmakers' prices for its
     * markets. Extra markets fetched per match are kept. A match no longer listed is removed with everything saved for
     * it only if it hasn't kicked off (postponed or called off): one that has started leaves the list too, and its
     * pre-match odds are kept for the match page after the game (and its bet windows found by it).
     */
    void save(String sport, String fetchedAt, int days, String markets, String bookmakers, Integer cost, List<Match> matches) {
        Set<String> ids = new HashSet<>();
        matches.forEach(m -> ids.add(m.id()));
        Set<String> replaced = new HashSet<>(BULK_MARKETS);
        if (markets != null) {
            replaced.addAll(List.of(markets.split(",")));
        }
        Set<String> replacedBooks = new HashSet<>(List.of(bookmakers.split(",")));   // another bookmaker's prices stay
        store.transaction(() -> {
            for (String old : notStarted(sport)) {
                if (!ids.contains(old)) {
                    odds.deleteEvent(old);
                }
            }
            for (Match m : matches) {
                odds.saveEvent(m);
                odds.savePrices(m.id(), m.bookmakers(), replaced, replacedBooks);
            }
            odds.saveFetch(sport, fetchedAt, days, cost);
            odds.saveList("odds_fetch_markets", "market", sport, markets);
            odds.saveList("odds_fetch_bookmakers", "bookmaker", sport, bookmakers);
        });
        games.linkOddsEvents();   // new matches: each to its game (once)
    }

    private void saveListed(String sport, List<Match> matches) {
        Set<String> ids = new HashSet<>();
        matches.forEach(m -> ids.add(m.id()));
        store.transaction(() -> {
            Set<String> waiting = new HashSet<>(notStarted(sport));
            for (String old : odds.unpricedEvents(sport)) {
                if (!ids.contains(old) && waiting.contains(old)) {   // (a started one: kept, see save)
                    odds.deleteEvent(old);
                }
            }
            matches.forEach(odds::saveEvent);
        });
    }

    /** The sports in season: free. A refusal here stops the whole refresh (e.g. a bad key). */
    private Set<String> activeSports() {
        try {
            OddsAnswer<Set<String>> answer = provider.activeSports();
            credits.remember(answer.quota());
            return answer.value();
        } catch (OddsRefused e) {
            throw new IllegalStateException("Could not load the sports list: " + e.getMessage(), e);
        }
    }

    /** A sport's saved matches that haven't kicked off yet: the only ones a list without them may remove. */
    private List<String> notStarted(String sport) {
        return odds.eventIdsBetween(sport, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(), "9999-12-31T00:00:00Z");
    }
}
