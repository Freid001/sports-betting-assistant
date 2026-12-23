package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import io.github.clockworkcastle.steward.endpoint.SaveWith;
import io.github.clockworkcastle.steward.endpoint.Stale;
import io.github.clockworkcastle.steward.Spends;
import org.springframework.http.ResponseEntity;

import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.Describe;

/**
 * The Odds API's calls, as Steward endpoints (odds-endpoints): each checked, counted and planned by Steward, priced by
 * the markets it asks for (1 credit each; Steward still learns the real cost from x-requests-last). Prices are always
 * fetched fresh (@Stale after 0s); the free list of upcoming matches at most every 30 minutes. OddsCalls makes them;
 * OddsSavers save each response with its fetch (odds-endpoints-save); TheOddsApiOdds turns them into our records.
 * Lists are comma-separated, so a call reads plainly in Steward's fetch log and lists.
 */
@Spends("odds-api")
@Cost(1)                                                           // a credit, unless a call says otherwise
public interface OddsEndpoints {

    @Cost(0)                                                       // free: the sports in season (read each refresh)
    ResponseEntity<String> sports();

    @Cost(0)                                                       // free: a sport's events between two times (a game looked up)
    @Stale(after = "0s")
    @SaveWith(OddsSavers.Events.class)
    ResponseEntity<String> events(String sport, String from, String to);

    @Cost(0)                                                       // free: the next days' matches, at most every 30 minutes
    @Stale(after = "30m")
    @SaveWith(OddsSavers.Upcoming.class)
    @Describe(what = "upcoming matches", why = "the matches to price")
    ResponseEntity<String> upcoming(String sport, int days);

    /** A credit per market, for every match in the days ahead. */
    @Stale(after = "0s")                                           // always fresh: every Refresh Odds buys new prices
    @SaveWith(OddsSavers.MatchOdds.class)
    @Describe(what = "match odds", why = "every match's price, for the value check")
    ResponseEntity<String> odds(String sport, @CostEach String markets, String bookmakers, int days);

    /** A credit per market, for one game's extra markets (saved with its prices). */
    @Stale(after = "0s")
    @SaveWith(OddsSavers.ExtraMarkets.class)
    @Describe(why = "a credit per market asked")
    ResponseEntity<String> extraMarkets(String sport, String event, @CostEach String markets, String bookmaker);

    /** A credit per market, for one game at a bet window ({@code point}: 30, HT, 60, 80; null: a test, not saved). */
    @Stale(after = "0s")
    @SaveWith(OddsSavers.BetWindow.class)
    @Describe(why = "a credit per market asked")
    ResponseEntity<String> betWindow(String sport, String event, @CostEach String markets, String bookmaker, String point);

    /** Which markets each bookmaker has for one game. */
    ResponseEntity<String> markets(String sport, String event, String regions);
}
