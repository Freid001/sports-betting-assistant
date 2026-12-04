package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;
import java.util.Map;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * A game as the Football and match pages list it: our game id ({@code id}; the odds provider's id when no game is
 * matched), the provider's id for it ({@code oddsId}), our game and team ids, the kick-off, the teams as the
 * provider spells them (the prices use those names), each bookmaker's markets, and a finished game's score.
 */
@Schema(description = "A game with its saved odds")
public record GameOdds(
        @Schema(description = "Our game id (the provider's id if no game is matched)", example = "191") String id,
        @Schema(description = "The odds provider's id for it, null if it isn't matched to one") String oddsId,
        @Schema(description = "Our game id (null: no game matched)", example = "191") Long gameId,
        @Schema(description = "Our home team's id", example = "57") Long homeTeamId,
        @Schema(description = "Our away team's id", example = "61") Long awayTeamId,
        @Schema(description = "Our tournament key", example = "soccer_epl") String sportKey,
        @Schema(example = "EPL") String competitionName,
        @Schema(description = "ISO-8601 UTC", example = "2026-11-21T15:00:00Z") String kickoffAt,
        @Schema(example = "Arsenal") String homeName,
        @Schema(example = "Chelsea") String awayName,
        @Schema(description = "Bookmaker -> when its extra markets were fetched") Map<String, String> extrasFetchedAt,
        List<Bookmaker> bookmakers,
        @Schema(description = "A finished game's score", example = "2–1") String result) {

    public GameOdds {
        extrasFetchedAt = extrasFetchedAt == null ? Map.of() : Map.copyOf(extrasFetchedAt);
        bookmakers = bookmakers == null ? List.of() : List.copyOf(bookmakers);
    }
}
