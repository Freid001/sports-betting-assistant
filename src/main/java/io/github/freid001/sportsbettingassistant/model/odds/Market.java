package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** A bookmaker's market for a match: its key ("h2h": the match result, "totals", "btts"...) and its prices. */
@Schema(description = "A market: its key and its prices")
public record Market(
        @Schema(description = "h2h (the match result), totals, spreads, btts, alternate_totals, player_goal_scorer_anytime...",
                example = "h2h") String key,
        @Schema(description = "When the bookmaker last changed it (ISO-8601 UTC), if known", example = "2026-11-21T14:02:11Z")
        String updatedAt,
        List<Price> prices) {

    public Market {
        prices = prices == null ? List.of() : List.copyOf(prices);
    }
}
