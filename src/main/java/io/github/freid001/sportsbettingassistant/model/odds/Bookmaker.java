package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** A bookmaker's markets for one match. */
@Schema(description = "A bookmaker's markets for one match")
public record Bookmaker(
        @Schema(example = "skybet") String key,
        @Schema(example = "Sky Bet") String title,
        List<Market> markets) {

    public Bookmaker {
        markets = markets == null ? List.of() : List.copyOf(markets);
    }
}
