package io.github.freid001.sportsbettingassistant.service;

import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.odds.Bookmaker;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswer;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;

/**
 * Extra markets (BTTS, goal lines, corners, player markets...): one call per saved match, and which markets each
 * bookmaker has for a match. Part of {@link OddsCacheService}, which checks the inputs and that odds are on.
 */
final class OddsExtras {

    private final OddsProvider provider;
    private final Store store;
    private final OddsRepository odds;
    private final Steward steward;   // the credits left (it reads every answer's headers)

    OddsExtras(OddsProvider provider, Store store, OddsRepository odds, Steward steward) {
        this.provider = provider;
        this.store = store;
        this.odds = odds;
        this.steward = steward;
    }

    /**
     * One call per saved match kicking off within {@code days} (only {@code onlyIds}, if given) for these markets
     * from this bookmaker; only those markets' saved prices are replaced. The provider charges per market returned.
     * Uses every credit left: stops when none are left, or on a refusal that would refuse every match.
     */
    OddsAnswers.Extras refresh(String sport, int days, String bookmaker, List<String> markets, Collection<String> onlyIds) {
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        List<String> ids = odds.eventIdsBetween(sport, now.toString(), now.plus(days, ChronoUnit.DAYS).toString());
        if (onlyIds != null) {
            ids = ids.stream().filter(onlyIds::contains).toList();
        }
        Map<String, Integer> returned = new TreeMap<>();
        int matches = 0, spent = 0, errors = 0;
        String stopped = null, lastError = null;
        for (String id : ids) {
            if (steward.balance(OddsApiAllowance.NAME).remaining() == 0) {
                stopped = "Stopped: no credits left this month.";
                break;
            }
            OddsAnswer<Match> answer;
            try {
                answer = provider.extraMarkets(sport, id, markets, bookmaker);   // saved by the call (save)
            } catch (OddsRefused e) {
                if (e.stopsEverything()) {
                    stopped = "Stopped: " + provider.name() + " answered " + e.status() + ".";
                    break;
                }
                errors++;   // e.g. the match has started and is no longer listed
                lastError = "HTTP " + e.status() + ": " + e.reason();
                continue;
            }
            int cost = answer.quota().cost();
            Set<String> got = OddsRepository.pricedMarkets(answer.value().bookmakers());
            got.forEach(m -> returned.merge(m, 1, Integer::sum));
            matches++;
            spent += cost;
        }
        return new OddsAnswers.Extras(sport, bookmaker, matches, spent, returned, errors, lastError, stopped);
    }

    /** Saves one match's extra markets: only those markets' saved prices from this bookmaker are replaced. */
    void save(String id, String bookmaker, List<String> markets, List<Bookmaker> books, int cost) {
        store.transaction(() -> {
            Set<String> got = odds.savePrices(id, books, new HashSet<>(markets), Set.of(bookmaker));
            odds.saveExtraFetch(id, bookmaker, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(), cost, got);
        });
    }

    /** Which markets each bookmaker in these regions has for one match (the provider charges 1 credit). */
    OddsAnswers.MarketsOffered offered(String sport, String eventId, String regions) {
        OddsAnswer<Match> answer;
        try {
            answer = provider.availableMarkets(sport, eventId, regions);
        } catch (OddsRefused e) {
            throw new IllegalArgumentException(provider.name() + " answered " + e.status() + ": " + e.reason(), e);
        }
        Map<String, List<String>> books = new TreeMap<>();
        for (Bookmaker b : answer.value().bookmakers()) {
            books.put(b.key(), b.markets().stream().map(m -> m.key()).sorted().toList());
        }
        Match m = answer.value();
        return new OddsAnswers.MarketsOffered(sport, eventId, m.homeName(), m.awayName(), answer.quota().cost(), books);
    }
}
