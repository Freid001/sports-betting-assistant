package io.github.freid001.sportsbettingassistant.controller;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Items;
import io.github.clockworkcastle.quartermaster.api.Meta;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Local odds cache: refresh costs credits, reading is free. */
@Tag(name = "Odds", description = "Bookmaker odds from The Odds API, saved locally: refreshing costs credits (500 a month free), reading is free.")
@RestController
@RequestMapping("/api/odds/cache")
public class OddsCacheController {

    private final OddsCacheService cache;

    /** Credits left this month on The Odds API. */
    public record Quota(@Schema(example = "481") String remaining, @Schema(example = "19") String used,
                        @Schema(description = "The Odds API answered") boolean ok) {
    }

    /** The bookmaker picked for the whole app (pages and live odds). */
    public record Bookmaker(@Schema(example = "skybet") String bookmaker) {
    }

    /** One of the configured tournaments. */
    public record Tournament(@Schema(description = "The Odds API's sport key", example = "soccer_epl") String key,
                             @Schema(example = "Premier League") String name,
                             @Schema(description = "On in Settings' Competitions") boolean on,
                             @Schema(description = "How many teams it has (0: not known)", example = "20") int teams) {
    }

    public OddsCacheController(OddsCacheService cache) {
        this.cache = cache;
    }

    private Meta source() {
        return OddsMeta.source(cache);
    }

    private Meta spent(int credits) {
        return OddsMeta.spent(cache, credits);
    }

    /**
     * Credits left this month on The Odds API. Uses the /sports call, which costs nothing,
     * and reads the quota headers it returns.
     */
    @Operation(summary = "Credits left this month", description = "From The Odds API's free /sports call.")
    @GetMapping("/quota")
    public ApiAnswer<Quota> quota() {
        try {
            var q = cache.quota();
            return ApiAnswer.of(new Quota(q.remaining() == null ? null : String.valueOf(q.remaining()),
                    q.used() == null ? null : String.valueOf(q.used()), true), spent(0));
        } catch (OddsRefused e) {
            return ApiAnswer.of(new Quota(null, null, false), source().warn(e.getMessage()));
        }
    }

    /** The bookmaker picked in Refresh Odds: {"bookmaker": "skybet"}. */
    @Operation(summary = "The bookmaker picked", description = "Answers e.g. {\"bookmaker\": \"skybet\"}.")
    @GetMapping("/bookmaker")
    public ApiAnswer<Bookmaker> bookmaker() {
        return ApiAnswer.of(new Bookmaker(cache.bookmaker()));
    }

    /** Picks the bookmaker for the whole app (pages and live odds); 400 for one not configured. */
    @Operation(summary = "Pick the bookmaker", description = "For the whole app: pages and live odds. 400 for one not configured.", parameters = {@Parameter(name = "key", description = "The bookmaker", example = "skybet")})
    @PostMapping("/bookmaker")
    public ApiAnswer<Bookmaker> setBookmaker(@RequestParam String key) {
        return ApiAnswer.of(new Bookmaker(cache.setBookmaker(key)));
    }

    /** The bookmakers you can pick in Refresh Odds and the extra markets each offers (for the pop-up). */
    @Operation(summary = "Bookmakers and their extra markets", description = "The bookmakers you can pick and the extra markets each offers.")
    @GetMapping("/extra-markets")
    public ApiAnswer<Map<String, List<String>>> extraMarkets() {
        return ApiAnswer.of(cache.extraMarkets());
    }

    /** Test: which markets each UK bookmaker has for one match (1 credit). */
    @Operation(summary = "Which markets each bookmaker has for a match", description = "For building the app. 1 credit.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id")})
    @PostMapping("/{sport}/events/{eventId}/markets")
    public ApiAnswer<OddsAnswers.MarketsOffered> availableMarkets(@PathVariable String sport, @PathVariable String eventId,
                                                @RequestParam(defaultValue = "uk") String regions) {
        var offered = cache.availableMarkets(sport, eventId, regions);
        return ApiAnswer.of(offered, spent(offered.credits()));
    }

    /** In-play prices for one match now (1 credit per market returned), saved under the point in the match. */
    @Operation(summary = "In-play prices now", description = "Saved under the point in the match. 1 credit per market returned.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id")})
    @PostMapping("/{sport}/events/{eventId}/live")
    public ApiAnswer<OddsAnswers.Live> refreshLive(@PathVariable String sport, @PathVariable String eventId,
                                           @RequestParam(defaultValue = "skybet") String bookmaker,
                                           @RequestParam String point) {
        var live = cache.refreshLive(sport, eventId, bookmaker, point);
        return ApiAnswer.of(live, spent(live.credits()));
    }

    /**
     * Test: in-play prices for these markets now (comma-separated, e.g. h2h,btts), not saved under any bet window.
     * 1 credit per market returned.
     */
    @Operation(summary = "Try in-play prices", description = "For building the app: not saved. 1 credit per market returned.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl"), @Parameter(name = "eventId", description = "The Odds API's event id"), @Parameter(name = "markets", description = "Comma-separated", example = "h2h,btts")})
    @PostMapping("/{sport}/events/{eventId}/live-test")
    public ApiAnswer<OddsAnswers.Live> testLive(@PathVariable String sport, @PathVariable String eventId,
                                        @RequestParam(defaultValue = "skybet") String bookmaker,
                                        @RequestParam String markets) {
        var live = cache.testLive(sport, eventId, bookmaker, List.of(markets.split(",")));
        return ApiAnswer.of(live, spent(live.credits()));
    }

    /** The in-play prices saved for a match, by point in the match (no API call). */
    @Operation(summary = "Saved in-play prices for a match", description = "By point in the match. No calls.", parameters = {@Parameter(name = "eventId", description = "The Odds API's event id"), @Parameter(name = "bookmaker", description = "The bookmaker", example = "skybet")})
    @GetMapping("/events/{eventId}/live")
    public ApiAnswer<OddsAnswers.LivePoints> live(@PathVariable String eventId, @RequestParam(defaultValue = "skybet") String bookmaker) {
        return ApiAnswer.of(cache.live(eventId, bookmaker), source());
    }

    @Operation(summary = "Tournaments with saved odds", description = "Their sport keys.")
    @GetMapping
    public ApiAnswer<Items<String>> list() {
        return ApiAnswer.of(Items.of(cache.cachedSports()));
    }

    /** My tournament list (the configured ones less those switched off in Settings). */
    @Operation(summary = "My tournaments", description = "The configured ones less those switched off in Settings.")
    @GetMapping("/tournaments")
    public ApiAnswer<Items<String>> tournaments() {
        return ApiAnswer.of(Items.of(cache.tournaments()));
    }

    /** Every configured tournament, whether it's on (Settings' Competitions) and how many teams it has (0: not known). */
    @Operation(summary = "Every configured tournament", description = "Whether it's on (Settings' Competitions) and how many teams it has (0: not known).")
    @GetMapping("/tournaments/all")
    public ApiAnswer<Items<Tournament>> allTournaments() {
        List<String> on = cache.tournaments();
        return ApiAnswer.of(Items.of(cache.allTournaments().stream().map(k -> {
            String name = OddsCacheService.footballName(k);
            String code = Competitions.CODES.get(name);
            int teams = code == null ? 0 : Competitions.CLUBS.getOrDefault(code, 0);
            return new Tournament(k, name, on.contains(k), teams);
        }).toList()));
    }

    /** Refresh every configured tournament that has fixtures. Costs markets x 1 credit per active tournament. */
    @Operation(summary = "Refresh odds for every tournament", description = "Those with games coming up. Costs markets x 1 credit per tournament.", parameters = {@Parameter(name = "markets", description = "Comma-separated", example = "h2h,totals"), @Parameter(name = "bookmakers", description = "Comma-separated", example = "skybet"), @Parameter(name = "days", description = "Games within this many days", example = "30")})
    @PostMapping("/refresh-all")
    public ApiAnswer<Items<OddsAnswers.Refreshed>> refreshAll(@RequestParam(defaultValue = "h2h,totals") String markets,
                                                  @RequestParam(defaultValue = "skybet") String bookmakers,
                                                  @RequestParam(defaultValue = "30") int days) {
        var done = cache.refreshAll(markets, bookmakers, days);
        return ApiAnswer.of(Items.of(done), spent(done.stream().mapToInt(OddsAnswers.Refreshed::credits).sum()));
    }

    /**
     * The matches coming up (The Odds API's events list: free, no credits), saved without odds. At most every 30
     * minutes unless force. [{sport, status, events}].
     */
    @Operation(summary = "List the matches coming up", description = "The Odds API's events list: free. Saved without odds. At most every 30 minutes unless force.", parameters = {@Parameter(name = "days", description = "Within this many days", example = "30"), @Parameter(name = "force", description = "Even if listed recently", example = "false")})
    @PostMapping("/list-matches")
    public ApiAnswer<Items<OddsAnswers.Listed>> listMatches(@RequestParam(defaultValue = "30") int days,
                                                @RequestParam(defaultValue = "false") boolean force) {
        return ApiAnswer.of(Items.of(cache.listMatches(days, force)), source());
    }

    @Operation(summary = "A tournament's saved odds", description = "404 if nothing's saved yet.", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl")})
    @GetMapping("/{sport}")
    public ApiAnswer<SavedOdds> read(@PathVariable String sport) {
        SavedOdds saved = cache.read(sport).orElseThrow(() -> new ErrorResponseException(HttpStatus.NOT_FOUND,
                ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Nothing cached for " + sport + " yet. Refresh it first."), null));
        return ApiAnswer.of(saved, OddsMeta.saved(cache, saved, false));
    }

    /** Costs markets x 1 credit (bookmakers up to 10 = one region). */
    @Operation(summary = "Refresh a tournament's odds", description = "Costs markets x 1 credit (up to 10 bookmakers are one region).", parameters = {@Parameter(name = "sport", description = "The sport key", example = "soccer_epl")})
    @PostMapping("/{sport}/refresh")
    public ApiAnswer<SavedOdds> refresh(@PathVariable String sport,
                                                   @RequestParam(defaultValue = "h2h,totals") String markets,
                                        @RequestParam(defaultValue = "skybet") String bookmakers,
                                        @RequestParam(defaultValue = "30") int days) {
        SavedOdds saved = cache.refresh(sport, markets, bookmakers, days);
        return ApiAnswer.of(saved, OddsMeta.saved(cache, saved, true));
    }
}
