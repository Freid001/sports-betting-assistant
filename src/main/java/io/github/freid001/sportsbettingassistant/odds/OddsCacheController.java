package io.github.freid001.sportsbettingassistant.odds;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.freid001.localapp.json.Json;

/** Local odds cache: refresh costs credits, reading is free. */
@Tag(name = "Odds", description = "Bookmaker odds from The Odds API, saved locally: refreshing costs credits (500 a month free), reading is free.")
@RestController
@RequestMapping("/api/odds/cache")
public class OddsCacheController {

    private final OddsCacheService cache;

    public OddsCacheController(OddsCacheService cache) {
        this.cache = cache;
    }

    /**
     * Credits left this month on The Odds API. Uses the /sports call, which costs nothing,
     * and reads the quota headers it returns.
     */
    @Operation(summary = "Credits left this month", description = "From The Odds API's free /sports call.")
    @GetMapping("/quota")
    public java.util.Map<String, Object> quota() {
        ResponseEntity<String> res = cache.quota();
        java.util.Map<String, Object> out = new java.util.LinkedHashMap<>();
        out.put("remaining", res.getHeaders().getFirst("x-requests-remaining"));
        out.put("used", res.getHeaders().getFirst("x-requests-used"));
        out.put("ok", res.getStatusCode().is2xxSuccessful());
        return out;
    }

    /** The bookmaker picked in Refresh Odds: {"bookmaker": "skybet"}. */
    @Operation(summary = "The bookmaker picked", description = "Answers e.g. {\"bookmaker\": \"skybet\"}.")
    @GetMapping("/bookmaker")
    public Map<String, String> bookmaker() {
        return Map.of("bookmaker", cache.bookmaker());
    }

    /** Picks the bookmaker for the whole app (pages and live odds); 400 for one not configured. */
    @Operation(summary = "Pick the bookmaker", description = "For the whole app: pages and live odds. 400 for one not configured.", parameters = {@Parameter(name = "key", description = "The bookmaker", example = "skybet")})
    @PostMapping("/bookmaker")
    public Map<String, String> setBookmaker(@RequestParam String key) {
        return Map.of("bookmaker", cache.setBookmaker(key));
    }

    /** The bookmakers you can pick in Refresh Odds and the extra markets each offers (for the pop-up). */
    @Operation(summary = "Bookmakers and their extra markets", description = "The bookmakers you can pick and the extra markets each offers.")
    @GetMapping("/extra-markets")
    public Map<String, List<String>> extraMarkets() {
        return cache.extraMarkets();
    }

    /** Test: which markets each UK bookmaker has for one match (1 credit). */
    @Operation(summary = "Which markets each bookmaker has for a match", description = "For building the app. 1 credit.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id")})
    @PostMapping("/{sport}/events/{eventId}/markets")
    public Map<String, Object> availableMarkets(@PathVariable String sport, @PathVariable String eventId,
                                                @RequestParam(defaultValue = "uk") String regions) {
        return cache.availableMarkets(sport, eventId, regions);
    }

    /** In-play prices for one match now (1 credit per market returned), saved under the point in the match. */
    @Operation(summary = "In-play prices now", description = "Saved under the point in the match. 1 credit per market returned.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id")})
    @PostMapping("/{sport}/events/{eventId}/live")
    public Map<String, Object> refreshLive(@PathVariable String sport, @PathVariable String eventId,
                                           @RequestParam(defaultValue = "skybet") String bookmaker,
                                           @RequestParam String point) {
        return cache.refreshLive(sport, eventId, bookmaker, point);
    }

    /**
     * Test: in-play prices for these markets now (comma-separated, e.g. h2h,btts), not saved under any bet window.
     * 1 credit per market returned.
     */
    @Operation(summary = "Try in-play prices", description = "For building the app: not saved. 1 credit per market returned.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id"), @Parameter(name = "markets", description = "Comma-separated", example = "h2h,btts")})
    @PostMapping("/{sport}/events/{eventId}/live-test")
    public Map<String, Object> testLive(@PathVariable String sport, @PathVariable String eventId,
                                        @RequestParam(defaultValue = "skybet") String bookmaker,
                                        @RequestParam String markets) {
        return cache.testLive(sport, eventId, bookmaker, List.of(markets.split(",")));
    }

    /** The in-play prices saved for a match, by point in the match (no API call). */
    @Operation(summary = "Saved in-play prices for a match", description = "By point in the match. No calls.", parameters = {@Parameter(name = "eventId", description = "The Odds API's event id"), @Parameter(name = "bookmaker", description = "The bookmaker", example = "skybet")})
    @GetMapping("/events/{eventId}/live")
    public Map<String, Object> live(@PathVariable String eventId, @RequestParam(defaultValue = "skybet") String bookmaker) {
        return cache.live(eventId, bookmaker);
    }

    @Operation(summary = "Tournaments with saved odds", description = "Their sport keys.")
    @GetMapping
    public List<String> list() {
        return cache.cachedSports();
    }

    /** My tournament list (the configured ones less those switched off in Settings). */
    @Operation(summary = "My tournaments", description = "The configured ones less those switched off in Settings.")
    @GetMapping("/tournaments")
    public List<String> tournaments() {
        return cache.tournaments();
    }

    /** Every configured tournament, whether it's on (Settings' Competitions) and how many teams it has (0: not known). */
    @Operation(summary = "Every configured tournament", description = "Whether it's on (Settings' Competitions) and how many teams it has (0: not known).")
    @GetMapping("/tournaments/all")
    public List<java.util.Map<String, Object>> allTournaments() {
        List<String> on = cache.tournaments();
        return cache.allTournaments().stream().map(k -> {
            String name = OddsCacheService.footballName(k);
            String code = io.github.freid001.sportsbettingassistant.football.Competitions.CODES.get(name);
            int teams = code == null ? 0 : io.github.freid001.sportsbettingassistant.football.Competitions.CLUBS.getOrDefault(code, 0);
            return java.util.Map.<String, Object>of("key", k, "name", name, "on", on.contains(k), "teams", teams);
        }).toList();
    }

    /** Refresh every configured tournament that has fixtures. Costs markets x 1 credit per active tournament. */
    @Operation(summary = "Refresh odds for every tournament", description = "Those with games coming up. Costs markets x 1 credit per tournament.", parameters = {@Parameter(name = "markets", description = "Comma-separated", example = "h2h,totals"), @Parameter(name = "bookmakers", description = "Comma-separated", example = "skybet"), @Parameter(name = "days", description = "Games within this many days", example = "30")})
    @PostMapping("/refresh-all")
    public ResponseEntity<String> refreshAll(@RequestParam(defaultValue = "h2h,totals") String markets,
                                             @RequestParam(defaultValue = "skybet") String bookmakers,
                                             @RequestParam(defaultValue = "30") int days) {
        return Json.ok(cache.refreshAll(markets, bookmakers, days));
    }

    /**
     * The matches coming up (The Odds API's events list: free, no credits), saved without odds. At most every 30
     * minutes unless force. [{sport, status, events}].
     */
    @Operation(summary = "List the matches coming up", description = "The Odds API's events list: free. Saved without odds. At most every 30 minutes unless force.", parameters = {@Parameter(name = "days", description = "Within this many days", example = "30"), @Parameter(name = "force", description = "Even if listed recently", example = "false")})
    @PostMapping("/list-matches")
    public ResponseEntity<String> listMatches(@RequestParam(defaultValue = "30") int days,
                                              @RequestParam(defaultValue = "false") boolean force) {
        return Json.ok(cache.listMatches(days, force));
    }

    @Operation(summary = "A tournament's saved odds", description = "404 if nothing's saved yet.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl")})
    @GetMapping("/{sport}")
    public ResponseEntity<String> read(@PathVariable String sport) {
        return cache.read(sport).map(Json::ok)
                .orElseGet(() -> Json.message(404, "Nothing cached for " + sport + " yet. Refresh it first."));
    }

    /** Costs markets x 1 credit (bookmakers up to 10 = one region). */
    @Operation(summary = "Refresh a tournament's odds", description = "Costs markets x 1 credit (up to 10 bookmakers are one region).", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl")})
    @PostMapping("/{sport}/refresh")
    public ResponseEntity<String> refresh(@PathVariable String sport,
                                          @RequestParam(defaultValue = "h2h,totals") String markets,
                                          @RequestParam(defaultValue = "skybet") String bookmakers,
                                          @RequestParam(defaultValue = "30") int days) {
        return cache.refresh(sport, markets, bookmakers, days);
    }
}
