package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A tournament's saved odds: its last Refresh Odds (null times when the games are only listed so far) and its games.
 * {@code markets} and {@code bookmakers} are what that refresh asked for, comma-separated.
 */
@Schema(description = "A tournament's saved odds and its games")
public record SavedOdds(
        @Schema(example = "soccer_epl") String sport,
        @Schema(description = "ISO-8601 UTC; null if odds haven't been fetched yet") String fetchedAt,
        @Schema(example = "30") Long days,
        @Schema(example = "2") String creditsUsed,
        @Schema(example = "h2h,totals") String markets,
        @Schema(example = "skybet") String bookmakers,
        List<GameOdds> events) {

    public SavedOdds {
        events = events == null ? List.of() : List.copyOf(events);
    }
}
