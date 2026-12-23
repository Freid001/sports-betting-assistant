package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.springframework.beans.factory.ObjectFactory;
import org.springframework.http.ResponseEntity;

import io.github.clockworkcastle.steward.StewardEndpoints.Args;
import io.github.clockworkcastle.steward.endpoint.Saver;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;

/**
 * Where OddsEndpoints' responses go (@SaveWith): Steward saves each with its fetch and logs it; a save that fails logs
 * nothing (odds-endpoints-save). A refusal never saves: each checks the status first and throws The Odds API's own
 * refusal. The odds service is looked up when a response arrives, not when Steward registers the endpoints: it needs them.
 */
public final class OddsSavers {

    private OddsSavers() {
    }

    /** Refresh Odds: a sport's matches and their prices (OddsCacheService.save). */
    public record MatchOdds(ObjectFactory<OddsCacheService> odds) implements Saver<ResponseEntity<String>, Args> {
        public void save(ResponseEntity<String> res, Args args) {
            String sport = args.text("sport");
            List<Match> matches = TheOddsApiOdds.matches(TheOddsApiOdds.body(TheOddsApiOdds.checked(res)), sport);
            odds.getObject().save(sport, now(), args.number("days").intValue(), args.text("markets"), args.text("bookmakers"),
                    TheOddsApiOdds.quota(res).lastCost(), matches);
        }
    }

    /** The next days' matches, without prices: replacing the unpriced ones no longer listed. */
    public record Upcoming(ObjectFactory<OddsCacheService> odds) implements Saver<ResponseEntity<String>, Args> {
        public void save(ResponseEntity<String> res, Args args) {
            String sport = args.text("sport");
            odds.getObject().saveListed(sport, TheOddsApiOdds.matches(TheOddsApiOdds.body(TheOddsApiOdds.checked(res)), sport));
        }
    }

    /** A sport's matches between two times (a game looked up): saved, nothing removed. */
    public record Events(ObjectFactory<OddsCacheService> odds) implements Saver<ResponseEntity<String>, Args> {
        public void save(ResponseEntity<String> res, Args args) {
            odds.getObject().saveEvents(TheOddsApiOdds.matches(TheOddsApiOdds.body(TheOddsApiOdds.checked(res)), args.text("sport")));
        }
    }

    /** One game's extra markets, saved with its prices. */
    public record ExtraMarkets(ObjectFactory<OddsCacheService> odds) implements Saver<ResponseEntity<String>, Args> {
        public void save(ResponseEntity<String> res, Args args) {
            String event = args.text("event");
            Match m = TheOddsApiOdds.match(TheOddsApiOdds.checked(res).getBody(), args.text("sport"), event);
            odds.getObject().saveExtraMarkets(event, args.text("bookmaker"), List.of(args.text("markets").split(",")),
                    m.bookmakers(), TheOddsApiOdds.quota(res).cost());
        }
    }

    /** One game's prices at a bet window, saved under it (none: a test; nothing back: what's saved is kept). */
    public record BetWindow(ObjectFactory<OddsCacheService> odds) implements Saver<ResponseEntity<String>, Args> {
        public void save(ResponseEntity<String> res, Args args) {
            String event = args.text("event"), point = args.text("point");
            Match m = TheOddsApiOdds.match(TheOddsApiOdds.checked(res).getBody(), args.text("sport"), event);
            if (point != null) {
                odds.getObject().saveBetWindow(event, args.text("bookmaker"), point, List.of(args.text("markets").split(",")),
                        m.bookmakers(), TheOddsApiOdds.quota(res).cost());
            }
        }
    }

    private static String now() {
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }
}
