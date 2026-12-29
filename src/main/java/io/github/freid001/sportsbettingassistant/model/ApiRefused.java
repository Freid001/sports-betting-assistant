package io.github.freid001.sportsbettingassistant.model;

/**
 * An outside API said no: {@code api} its name, {@code status} the HTTP status, {@code reason} its own message (shown
 * on the page, never logged: see {@link Failures#forLog}). An IllegalStateException, so a page gets a 503 Problem Detail.
 */
public class ApiRefused extends IllegalStateException {

    private final String api;
    private final int status;
    private final String reason;

    /** "GOAL API 429: too many requests". */
    public ApiRefused(String api, int status, String reason) {
        this(api + " " + status + (reason == null || reason.isBlank() ? "" : ": " + reason), api, status, reason);
    }

    protected ApiRefused(String message, String api, int status, String reason) {
        super(message);
        this.api = api;
        this.status = status;
        this.reason = reason;
    }

    public String api() {
        return api;
    }

    public int status() {
        return status;
    }

    public String reason() {
        return reason;
    }
}
