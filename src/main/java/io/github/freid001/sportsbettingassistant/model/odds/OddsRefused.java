package io.github.freid001.sportsbettingassistant.model.odds;

/**
 * The odds provider said no: no key (503), a bad key (401), out of allowance or too fast (429), or not found (404).
 * {@code status} is the HTTP status, {@code reason} the provider's own message. An IllegalStateException, so a page
 * gets a 503 ProblemDetail saying why.
 */
public class OddsRefused extends IllegalStateException {

    private final int status;
    private final String reason;

    public OddsRefused(int status, String reason) {
        super("The odds provider answered " + status + (reason == null || reason.isBlank() ? "" : ": " + reason));
        this.status = status;
        this.reason = reason;
    }

    public int status() {
        return status;
    }

    public String reason() {
        return reason;
    }

    /** No key, a bad key, or out of allowance: asking again for another match won't help. */
    public boolean stopsEverything() {
        return status == 401 || status == 429 || status == 503;
    }
}
