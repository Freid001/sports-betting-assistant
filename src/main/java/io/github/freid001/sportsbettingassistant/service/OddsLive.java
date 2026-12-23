package io.github.freid001.sportsbettingassistant.service;

import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.odds.Bookmaker;
import io.github.freid001.sportsbettingassistant.model.odds.Market;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswer;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;

/**
 * In-play prices: fetched for one match at a bet window (30, HT, 60, 80) and saved apart from the pre-match prices
 * under that point, so the match page's timeline shows them again without another call. Part of
 * {@link OddsCacheService}, which checks the inputs and that odds are on.
 */
final class OddsLive {

    /** Markets fetched in-play: the match result plus whichever of these the bookmaker offers. */
    static final List<String> LIVE_MARKETS = List.of("alternate_totals", "totals", "btts", "draw_no_bet");
    /** The points in a match that in-play prices are saved for (the match page's timeline). */
    static final List<String> LIVE_POINTS = List.of("30", "HT", "60", "80");

    private final OddsProvider provider;
    private final Store store;
    private final OddsRepository odds;
    private final Steward steward;   // the credits left (it reads every answer's headers)

    OddsLive(OddsProvider provider, Store store, OddsRepository odds, Steward steward) {
        this.provider = provider;
        this.store = store;
        this.odds = odds;
        this.steward = steward;
    }

    /** The markets to ask for: exactly {@code only} (those the bookmaker offers; h2h and totals always), or the usual. */
    static List<String> marketsToAsk(List<String> offered, List<String> only) {
        List<String> markets = new ArrayList<>();
        if (only == null || only.isEmpty()) {
            markets.add("h2h");
            offered.stream().filter(LIVE_MARKETS::contains).forEach(markets::add);
        } else {
            for (String m : only) {
                // h2h and totals (the main goal line) are the featured markets: always there, not in "offered"
                if (("h2h".equals(m) || "totals".equals(m) || offered.contains(m)) && !markets.contains(m)) {
                    markets.add(m);
                }
            }
        }
        return markets;
    }

    /**
     * Fetches the in-play prices now; saved under {@code point} if {@code save} (a test isn't). Nothing back (after
     * full time, or the bookmaker has suspended its markets) keeps what was saved and says so.
     */
    OddsAnswers.Live fetch(String sport, String eventId, String bookmaker, String point, List<String> markets, boolean save) {
        if (steward.balance(OddsApiAllowance.NAME).remaining() == 0) {
            throw new IllegalStateException("No odds credits left this month.");
        }
        OddsAnswer<Match> answer = provider.betWindowOdds(sport, eventId, markets, bookmaker, save ? point : null);   // saved by the call
        List<Market> got = priced(answer.value().bookmakers(), bookmaker, markets);
        String fetchedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        return new OddsAnswers.Live(eventId, bookmaker, point, fetchedAt, answer.quota().cost(), markets, got);
    }

    /** Saves a match's prices at a bet window; nothing back keeps what was saved for it (and the call isn't logged). */
    void save(String eventId, String bookmaker, String point, List<String> markets, List<Bookmaker> books, int cost) {
        List<Market> got = priced(books, bookmaker, markets);
        String fetchedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
        store.transaction(() -> odds.saveLivePoint(eventId, bookmaker, point, fetchedAt, cost, got));
    }

    /** This bookmaker's markets that came back with prices; none: an error (after full time, or suspended). */
    private static List<Market> priced(List<Bookmaker> books, String bookmaker, List<String> markets) {
        List<Market> got = new ArrayList<>();
        for (Bookmaker b : books) {
            if (bookmaker.equals(b.key())) {
                b.markets().stream().filter(m -> !m.prices().isEmpty()).forEach(got::add);
            }
        }
        if (got.isEmpty()) {
            throw new IllegalStateException("The bookmaker has no in-play odds for this match right now (asked for "
                    + String.join(", ", markets) + "). Nothing was charged and the saved odds are kept.");
        }
        return got;
    }

    /** The in-play prices saved for a match, by point (no call). */
    OddsAnswers.LivePoints saved(String eventId, String bookmaker) {
        return new OddsAnswers.LivePoints(eventId, bookmaker, odds.livePoints(eventId, bookmaker));
    }
}
