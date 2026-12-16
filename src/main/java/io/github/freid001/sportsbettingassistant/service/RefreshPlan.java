package io.github.freid001.sportsbettingassistant.service;

/**
 * Refresh Matches' calls, one at a time, in the order a refresh makes them: what StatsRefreshService.plan lists, the
 * estimate counts and a refresh makes. Which are due is Steward's (GoalEndpoints); how they read in the Settings
 * pop-ups is too (@Describe, GoalCallNames). Plain words only: GOAL API's paths stay in vendor/goalapi.
 */
final class RefreshPlan {

    /** Which GoalEndpoints call it is. */
    enum Kind { TEAMS, FIXTURES, RESULTS, TABLE, SCORERS, SQUAD }

    /** A refresh part (its Steward action class in model/actions): teams, fixtures, results or squads. */
    static String part(Kind kind) {
        return switch (kind) {
            case TEAMS -> "teams";
            case FIXTURES -> "fixtures";
            case RESULTS, TABLE, SCORERS -> "results";
            case SQUAD -> "squads";
        };
    }

    /** One call: its kind, the competition (or the team, for a squad), whether it's due now, and how many calls it is. */
    record Call(Kind kind, String code, long teamId, boolean due, long units) {

        String part() {
            return RefreshPlan.part(kind);
        }

        /** The refresh's progress line ("Results in PL", "Squads"). */
        String step() {
            return switch (kind) {
                case TEAMS -> "Teams in " + code;
                case FIXTURES -> "Fixtures in " + code;
                case RESULTS -> "Results in " + code;
                case TABLE -> "Table for " + code;
                case SCORERS -> "Top scorers in " + code;
                case SQUAD -> "Squads";
            };
        }
    }

    /** A competition's call: units is its calls (a season's results: its pages). */
    static Call competition(Kind kind, String code, boolean due, long units) {
        return new Call(kind, code, 0, due, units);
    }

    /** A team's squad. */
    static Call squad(long teamId, boolean due) {
        return new Call(Kind.SQUAD, null, teamId, due, 1);
    }

    private RefreshPlan() {
    }
}
