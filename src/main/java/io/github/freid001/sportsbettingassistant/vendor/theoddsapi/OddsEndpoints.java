package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import org.springframework.http.ResponseEntity;

import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.CostEach;
import io.github.clockworkcastle.steward.endpoint.Describe;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/**
 * The Odds API's calls, as Steward endpoints (odds-endpoints): each checked, counted and planned by Steward, priced by
 * the markets it asks for (1 credit each; Steward still learns the real cost from x-requests-last). Prices are always
 * fetched fresh, so none goes stale by age. OddsCalls makes them; TheOddsApiOdds turns the answers into our records.
 * Lists are comma-separated, so a call reads plainly in Steward's fetch log and lists.
 */
@StewardApi("odds-api")
@Cost(1)                                                           // a credit, unless a call says otherwise
public interface OddsEndpoints {

    @Cost(0)                                                       // free: the sports in season
    ResponseEntity<String> sports();

    @Cost(0)                                                       // free: a sport's events between two times
    ResponseEntity<String> events(String sport, String from, String to);

    /** A credit per market, for every match in the days ahead. */
    @Describe(what = "match odds", why = "every match's price, for the value check")
    ResponseEntity<String> odds(String sport, @CostEach String markets, String bookmakers, int days);

    /** A credit per market, for one game. */
    @Describe(why = "a credit per market asked")
    ResponseEntity<String> eventOdds(String sport, String event, @CostEach String markets, String bookmaker);

    /** Which markets each bookmaker has for one game. */
    ResponseEntity<String> markets(String sport, String event, String regions);
}
