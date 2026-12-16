package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import org.springframework.http.ResponseEntity;

import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.StewardApi;

/**
 * The Odds API's calls, as Steward endpoints (odds-endpoints): each checked, counted and planned by Steward, priced by
 * the markets it asks for (1 credit each; Steward still learns the real cost from x-requests-last). Prices are always
 * fetched fresh, so none goes stale by age. OddsCalls makes them; TheOddsApiOdds turns the answers into our records.
 * Lists are comma-separated, so a call reads plainly in Steward's fetch log and lists.
 */
@StewardApi("odds-api")
public interface OddsEndpoints {

    @Cost("0")                                                     // free: the sports in season
    ResponseEntity<String> sports();

    @Cost("0")                                                     // free: a sport's events between two times
    ResponseEntity<String> events(String sport, String from, String to);

    @Cost("#markets.split(',').length")                            // a credit per market, for every match in the days ahead
    ResponseEntity<String> odds(String sport, String markets, String bookmakers, int days);

    @Cost("#markets.split(',').length")                            // a credit per market, for one game
    ResponseEntity<String> eventOdds(String sport, String event, String markets, String bookmaker);

    @Cost("1")                                                     // which markets each bookmaker has for one game
    ResponseEntity<String> markets(String sport, String event, String regions);
}
