package io.github.freid001.sportsbettingassistant.model.odds;

import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;

/**
 * A match as an odds provider lists it: its id there, our tournament key ({@code sportKey}, e.g. soccer_epl), the
 * teams as the provider spells them (the prices use those names), the kick-off in ISO-8601 UTC, and each bookmaker's
 * markets (none when only listed).
 */
public record Match(String id, String sportKey, String competitionName, String kickoffAt, String homeName,
                    String awayName, List<Bookmaker> bookmakers) {

    public Match {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("A match needs its id");
        }
        if (kickoffAt != null) {
            try {
                kickoffAt = Instant.parse(kickoffAt).toString();   // ISO-8601 UTC, e.g. 2026-11-21T15:00:00Z
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("Kick-off must be an ISO-8601 time: " + kickoffAt);
            }
        }
        bookmakers = bookmakers == null ? List.of() : List.copyOf(bookmakers);
    }

    /** Every market key that has prices, from any bookmaker. */
    public List<String> pricedMarkets() {
        return bookmakers.stream().flatMap(b -> b.markets().stream())
                .filter(m -> !m.prices().isEmpty()).map(Market::key).distinct().sorted().toList();
    }
}
