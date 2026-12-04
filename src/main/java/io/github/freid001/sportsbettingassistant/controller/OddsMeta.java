package io.github.freid001.sportsbettingassistant.controller;

import java.time.Instant;
import java.time.format.DateTimeParseException;

import io.github.clockworkcastle.quartermaster.api.Meta;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;

/** The meta of an odds answer (D21): where the odds come from, when they were fetched, and the credits spent and left. */
final class OddsMeta {

    private OddsMeta() {
    }

    /** Where the odds come from (the provider's name). */
    static Meta source(OddsCacheService cache) {
        return Meta.none().source(cache.source());
    }

    /** An answer that spent credits: where from, what it spent, the credits left (as the provider last said). */
    static Meta spent(OddsCacheService cache, int credits) {
        return source(cache).usage(cache.usage(credits));
    }

    /** A tournament's saved odds: when they were fetched, and (just refreshed) what that spent. */
    static Meta saved(OddsCacheService cache, SavedOdds saved, boolean refreshed) {
        Meta meta = refreshed ? spent(cache, credits(saved.creditsUsed())) : source(cache);
        return meta.asOf(instant(saved.fetchedAt()));
    }

    private static int credits(String used) {
        try {
            return used == null ? 0 : Integer.parseInt(used.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static Instant instant(String iso) {
        try {
            return iso == null ? null : Instant.parse(iso);
        } catch (DateTimeParseException e) {
            return null;
        }
    }
}
