package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/** The odds endpoints' other answers. */
public final class OddsAnswers {

    private OddsAnswers() {
    }

    /** One tournament in a Refresh Odds of them all. status: refreshed, inactive (no games: free) or "error 500". */
    @Schema(description = "One tournament in a Refresh Odds")
    public record Refreshed(@Schema(example = "soccer_epl") String sport,
                            @Schema(example = "refreshed") String status,
                            @Schema(example = "10") Integer events,
                            @Schema(example = "2") int credits) {
    }

    /** One tournament in a free match list. status: listed, inactive or "error 500". */
    @Schema(description = "One tournament in the free match list")
    public record Listed(@Schema(example = "soccer_epl") String sport,
                        @Schema(example = "listed") String status,
                        @Schema(example = "10") Integer events) {
    }

    /** A whole Refresh Odds as the server decides it: the match result per tournament, then the extra markets. */
    @Schema(description = "A whole Refresh Odds")
    public record OddsRefreshed(@Schema(description = "The match result, per tournament") List<Refreshed> results,
                                @Schema(description = "The extra markets, per tournament with matches in scope") List<Extras> extras) {
    }

    /** The extra markets fetched for a tournament's matches, what they cost, and why it stopped, if it did. */
    @Schema(description = "Extra markets fetched for a tournament")
    public record Extras(@Schema(example = "soccer_epl") String sport,
                        @Schema(example = "skybet") String bookmaker,
                        @Schema(example = "4") int matches,
                        @Schema(example = "12") int credits,
                        @Schema(description = "Market -> how many matches it came back for") Map<String, Integer> markets,
                        @Schema(example = "0") int errors,
                        String lastError,
                        @Schema(description = "Why it stopped early, if it did") String stopped) {
    }

    /** In-play prices just fetched for a match (saved under {@code point}, unless it was a test). */
    @Schema(description = "In-play prices just fetched")
    public record Live(String eventId,
                      @Schema(example = "skybet") String bookmaker,
                      @Schema(example = "HT") String point,
                      String fetchedAt,
                      @Schema(example = "3") int credits,
                      @Schema(description = "The markets asked for") List<String> asked,
                      List<Market> markets) {
    }

    /** The in-play prices saved for a match, by point in the match. */
    @Schema(description = "Saved in-play prices for a match")
    public record LivePoints(String eventId,
                            @Schema(example = "skybet") String bookmaker,
                            Map<String, LivePoint> points) {
    }

    /** Which markets each bookmaker has for one match. */
    @Schema(description = "Which markets each bookmaker has for a match")
    public record MarketsOffered(String sport, String eventId,
                                @Schema(example = "Arsenal") String home,
                                @Schema(example = "Chelsea") String away,
                                @Schema(example = "1") int credits,
                                @Schema(description = "Bookmaker -> its markets") Map<String, List<String>> bookmakers) {
    }

    /** A saved match: its tournament and the odds provider's id. */
    public record EventRef(String sport, String id) {
    }
}
