package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.List;

import io.swagger.v3.oas.annotations.media.Schema;

/** The in-play prices saved at one point in a match (30, HT, 60, 80). */
@Schema(description = "In-play prices at one point in a match")
public record LivePoint(
        @Schema(description = "ISO-8601 UTC") String fetchedAt,
        @Schema(example = "3") int credits,
        List<Market> markets) {

    public LivePoint {
        markets = markets == null ? List.of() : List.copyOf(markets);
    }
}
