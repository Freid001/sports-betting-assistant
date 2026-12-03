package io.github.freid001.sportsbettingassistant.model.odds;

import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * Where odds come from (a port): the app asks in our records; each vendor has an adapter (The Odds API:
 * {@code vendor/theoddsapi/TheOddsApiOdds}). Failures are {@link OddsRefused}. Sport keys and event ids are checked
 * by the caller ({@code OddsIds.safe}).
 */
public interface OddsProvider {

    /** The provider's name, as the pages and the trace say it. */
    String name();

    /** Whether it can be asked at all (e.g. its key is saved). */
    boolean ready();

    /** The sports in season now. Free. */
    OddsAnswer<Set<String>> activeSports();

    /** A sport's matches kicking off between two times, without prices. Free. */
    OddsAnswer<List<Match>> listMatches(String sport, Instant from, Instant to);

    /** A sport's matches between two times with these markets from these bookmakers: one call for them all. */
    OddsAnswer<List<Match>> matchOdds(String sport, List<String> markets, List<String> bookmakers, Instant from, Instant to);

    /** One match's markets from one bookmaker, before or during the match. */
    OddsAnswer<Match> eventOdds(String sport, String eventId, List<String> markets, String bookmaker);

    /** Which markets each bookmaker in these regions has for one match (the markets come back without prices). */
    OddsAnswer<Match> availableMarkets(String sport, String eventId, String regions);

    /** The allowance now. Free. */
    Quota quota();

    /** When the allowance starts again (null: not known). */
    default Instant resetsAt() {
        return null;
    }
}
