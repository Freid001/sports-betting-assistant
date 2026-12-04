package io.github.freid001.sportsbettingassistant.model.odds;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * One price in a market: what you'd back ({@code name}: a team, "Draw", "Over", "Yes"), decimal odds above 1, and the
 * line it's for ({@code point}: 2.5 goals, -1 handicap), if any. {@code description}: the player, in player markets.
 */
@Schema(description = "One price in a market")
@JsonInclude(JsonInclude.Include.NON_NULL)   // no line, no player: left out
public record Price(
        @Schema(description = "What it's on: a team, Draw, Over, Under, Yes, No", example = "Arsenal") String name,
        @Schema(description = "The player, in player markets", example = "Bukayo Saka") String description,
        @Schema(description = "The line: goals for totals, the handicap for spreads", example = "2.5") Double point,
        @Schema(description = "Decimal odds, above 1", example = "1.8") double price) {

    public Price {
        if (!(price > 1)) {
            throw new IllegalArgumentException("Decimal odds must be above 1: " + price);
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("A price needs what it's on");
        }
    }

    /** True if these decimal odds can be a price (above 1). */
    public static boolean valid(Double odds) {
        return odds != null && odds > 1;
    }
}
