package io.github.freid001.sportsbettingassistant.model.odds;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Where odds come from (a port): the app asks in our records; each vendor has an adapter (The Odds API:
 * {@code vendor/theoddsapi/TheOddsApiOdds}). The adapter's calls save what they fetch (The Odds API's: Steward's savers),
 * so a caller only reads what came back. Failures are {@link OddsRefused}. Sport keys and event ids are checked
 * by the caller ({@code OddsIds.safe}).
 */
public interface OddsProvider {

    /** The provider's name, as the pages and the trace say it. */
    String name();

    /** Whether it can be asked at all (e.g. its key is saved). */
    boolean ready();

    /** The sports in season now. Free. */
    OddsAnswer<Set<String>> activeSports();

    /** A sport's matches kicking off between two times, without prices (saved; nothing removed). Free. */
    OddsAnswer<List<Match>> listMatches(String sport, Instant from, Instant to);

    /** A sport's matches in the next {@code days}, without prices (saved, replacing unpriced ones no longer listed). Free. */
    OddsAnswer<List<Match>> upcoming(String sport, int days);

    /** Whether a sport's upcoming matches are due to be listed again (by default always). */
    default boolean upcomingDue(String sport, int days) {
        return true;
    }

    /** A sport's matches starting in the next {@code days} with these markets from these bookmakers: one call for them all. */
    OddsAnswer<List<Match>> matchOdds(String sport, List<String> markets, List<String> bookmakers, int days);

    /** One match's extra markets from one bookmaker, before it (saved with its prices). */
    OddsAnswer<Match> extraMarkets(String sport, String eventId, List<String> markets, String bookmaker);

    /** One match's markets from one bookmaker at a bet window ({@code point}; null: a test, not saved). */
    OddsAnswer<Match> betWindowOdds(String sport, String eventId, List<String> markets, String bookmaker, String point);

    /** Which markets each bookmaker in these regions has for one match (the markets come back without prices). */
    OddsAnswer<Match> availableMarkets(String sport, String eventId, String regions);

    /** The allowance now. Free. */
    Quota quota();

    /** When the allowance starts again (null: not known). */
    default Instant resetsAt() {
        return null;
    }
}
