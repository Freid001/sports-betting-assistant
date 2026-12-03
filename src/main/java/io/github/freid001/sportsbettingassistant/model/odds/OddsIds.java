package io.github.freid001.sportsbettingassistant.model.odds;

import java.util.regex.Pattern;

/** Sport keys, event ids and bookmaker keys are checked before they go into a URL or a query. */
public final class OddsIds {

    private static final Pattern SAFE_ID = Pattern.compile("[A-Za-z0-9_]+");

    private OddsIds() {
    }

    /** The id, if it's letters, digits and underscores only; an IllegalArgumentException (400) otherwise. */
    public static String safe(String value) {
        if (value == null || !SAFE_ID.matcher(value).matches()) {
            throw new IllegalArgumentException("Invalid id: " + value);
        }
        return value;
    }
}
