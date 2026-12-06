package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import io.github.freid001.sportsbettingassistant.model.Competitions;

/**
 * Refresh Matches' calls, one at a time (call-breakdown): what StatsRefreshService.plan lists, the estimate counts, the
 * Settings breakdowns show and a refresh makes. Plain words only: GOAL API's paths stay in vendor/goalapi.
 */
final class RefreshPlan {

    /** Which GoalStats call it is. */
    enum Kind { TEAMS, FIXTURES, RESULTS, TABLE, SCORERS, SQUAD }

    /** A refresh part's Steward action (BettingActions): teams, fixtures, results or squads. */
    static String part(Kind kind) {
        return switch (kind) {
            case TEAMS -> "teams";
            case FIXTURES -> "fixtures";
            case RESULTS, TABLE, SCORERS -> "results";
            case SQUAD -> "squads";
        };
    }

    /**
     * One call: its kind, the competition (or the team, for a squad), its words, a group to show it under (the
     * competition, a squad's kick-off day), whether it's due now, and how many calls it is (a season's results: pages).
     */
    record Call(Kind kind, String code, long teamId, String label, String why, String group, boolean due, long units) {

        /** Why it isn't due, in plain words (Steward's breakdown shows it): what's saved is still current. */
        String notDueBecause() {
            if (due) {
                return null;
            }
            return switch (kind) {
                case TEAMS -> "saved this season";
                case FIXTURES -> "saved under 6 hours ago";
                case RESULTS, TABLE, SCORERS -> "no game finished since the last refresh";
                case SQUAD -> "saved after their last game";
            };
        }

        String part() {
            return RefreshPlan.part(kind);
        }

        /** The refresh's progress line, as before ("Results in PL", "Squads"). */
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

        Call notDue() {
            return new Call(kind, code, teamId, label, why, group, false, units);
        }
    }

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
            .withZone(ZoneId.of("Europe/London"));

    /** A competition's call; other: one of the leagues its clubs play in. */
    static Call competition(Kind kind, String code, boolean due, long pages, boolean seasonSaved, boolean other) {
        String name = Competitions.NAMES.getOrDefault(code, code);
        String label = name + " · " + switch (kind) {
            case TEAMS -> "teams list";
            case FIXTURES -> "fixtures";
            case RESULTS -> seasonSaved ? "latest results" : "results, up to " + pages + " pages";
            case TABLE -> "table";
            case SCORERS -> "top scorers";
            case SQUAD -> throw new IllegalArgumentException("a squad is a team's");
        };
        String why = switch (kind) {
            case TEAMS -> "its clubs and their GOAL API ids (once a season)";
            case FIXTURES -> "kick-off times for the next 30 days";
            case RESULTS -> seasonSaved ? "scores since the last refresh, for form and the model"
                    : "the season's scores so far, for form and the model";
            case TABLE -> "league positions";
            case SCORERS -> "goalscorers for the player odds and pop-ups";
            case SQUAD -> "";
        } + (other ? " (a league its clubs play in)" : "");
        return new Call(kind, code, 0, label, why, name, due, kind == Kind.RESULTS ? pages : 1);
    }

    /** A team's squad, under its next kick-off's day. */
    static Call squad(long teamId, String team, Instant kickoff, boolean due) {
        return new Call(Kind.SQUAD, null, teamId, team + " · squad", "players and their season stats for the match page",
                kickoff == null ? null : "Playing " + DAY.format(kickoff), due, 1);
    }

    private RefreshPlan() {
    }
}
