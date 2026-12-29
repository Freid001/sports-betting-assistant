package io.github.freid001.sportsbettingassistant.model;

/**
 * What a failure may say in the log: names only (the template's rule: no bodies, SQL, values or keys). An API's
 * refusal is its name and status ("GOAL API 429"); anything else is its type ("DataIntegrityViolationException"),
 * as a database error's message holds its SQL and a parse error's the text it couldn't read.
 */
public final class Failures {

    private Failures() {
    }

    public static String forLog(Throwable e) {
        if (e instanceof ApiRefused r) {
            return r.api() + " " + r.status();
        }
        return e == null ? "unknown" : e.getClass().getSimpleName();
    }
}
