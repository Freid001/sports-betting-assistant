package io.github.freid001.sportsbettingassistant.model.stats;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What the stats endpoints answer (/api/football/data/...): our saved results, fixtures, tables, scorers, squads and
 * head to head, as records. The names are the ones the match page has always read (football-data.org's: utcDate,
 * homeTeam, score.fullTime, playedGames...), kept so the pages didn't have to change (B20).
 */
public final class StatsAnswers {

    private StatsAnswers() {
    }

    // ---------------------------------------------------------------- matches (results and fixtures)

    /** A team in a match: our team id, its names and badge. */
    public record MatchTeam(@Schema(description = "Our team id", example = "57") Long id,
                            @Schema(example = "Arsenal FC") String name,
                            @Schema(example = "Arsenal") String shortName,
                            @Schema(example = "ARS") String tla,
                            @Schema(description = "Its badge's address") String crest) {
    }

    /** The competition a match is in. */
    public record MatchCompetition(@Schema(example = "PL") String code,
                                   @Schema(example = "Premier League") String name,
                                   @Schema(description = "LEAGUE or CUP", example = "LEAGUE") String type) {
    }

    /** Goals for each side (null: not played yet). */
    public record Goals(@Schema(example = "2") Long home, @Schema(example = "1") Long away) {
    }

    /** The score at full time and, where known, half time. */
    public record Score(Goals fullTime, @JsonInclude(JsonInclude.Include.NON_NULL) Goals halfTime) {
    }

    /** A result or a fixture. */
    @Schema(description = "A result or a fixture")
    public record Match(@Schema(description = "Our game id", example = "191") long id,
                        @Schema(description = "The kick-off, ISO-8601 UTC", example = "2026-11-21T15:00:00Z") String utcDate,
                        @Schema(description = "SCHEDULED, TIMED, LIVE, FINISHED...", example = "FINISHED") String status,
                        @Schema(example = "REGULAR_SEASON") String stage,
                        @Schema(example = "GROUP_A") String group,
                        @Schema(example = "12") Long matchday,
                        MatchCompetition competition,
                        MatchTeam homeTeam,
                        MatchTeam awayTeam,
                        Score score) {
    }

    // ---------------------------------------------------------------- league tables

    /** A competition by its code and name. */
    public record CompetitionName(@Schema(example = "PL") String code, @Schema(example = "Premier League") String name) {
    }

    /** A team in a table or a scorer list. */
    public record TeamName(@Schema(example = "57") Long id, @Schema(example = "Arsenal FC") String name,
                           @Schema(example = "Arsenal") String shortName) {
    }

    /** One row of a league table. */
    public record TableRow(@Schema(example = "1") int position, TeamName team,
                           @Schema(example = "12") int playedGames, @Schema(example = "9") int won,
                           @Schema(example = "1") int draw, @Schema(example = "2") int lost,
                           @Schema(example = "28") int points, @Schema(example = "25") int goalsFor,
                           @Schema(example = "10") int goalsAgainst, @Schema(example = "15") int goalDifference) {

        /** The same row at another position. */
        public TableRow at(int place) {
            return new TableRow(place, team, playedGames, won, draw, lost, points, goalsFor, goalsAgainst, goalDifference);
        }
    }

    /** A table: TOTAL (the whole league or stage). */
    public record Standing(@Schema(example = "TOTAL") String type, List<TableRow> table) {
        public Standing {
            table = table == null ? List.of() : List.copyOf(table);
        }
    }

    /** A competition's table: GOAL API's own, or worked out from the saved results (calculated). */
    @Schema(description = "A league table")
    public record Standings(CompetitionName competition,
                            @JsonInclude(JsonInclude.Include.NON_NULL)
                            @Schema(description = "Worked out from the saved results (no table saved)") Boolean calculated,
                            List<Standing> standings) {
        public Standings {
            standings = standings == null ? List.of() : List.copyOf(standings);
        }
    }

    // ---------------------------------------------------------------- top scorers

    /** A scorer: our player id (the same as in the squads), his name and position. */
    public record ScorerPlayer(@Schema(example = "7") Long id, @Schema(example = "Bukayo Saka") String name,
                               @Schema(description = "null until the next Refresh Matches", example = "Offence") String position) {
    }

    /** One line of a scorer table. */
    public record Scorer(ScorerPlayer player, TeamName team, @Schema(example = "9") Long goals,
                         @Schema(example = "4") Long assists, @Schema(example = "2") Long penalties,
                         @Schema(example = "12") Long playedMatches) {
    }

    /** A competition's top scorers, most goals first, and when GOAL API last updated them. */
    @Schema(description = "Top scorers")
    public record Scorers(CompetitionName competition, List<Scorer> scorers,
                          @Schema(description = "When GOAL API last updated it (null: not said)") String updatedAt) {
        public Scorers {
            scorers = scorers == null ? List.of() : List.copyOf(scorers);
        }

        /** No scorer table saved: an empty one (optional, not an error). */
        public static Scorers none() {
            return new Scorers(null, List.of(), null);
        }
    }

    // ---------------------------------------------------------------- squads

    /** A player in a team's squad, with his season so far. */
    @Schema(description = "A squad player")
    public record SquadPlayer(@Schema(description = "Our player id", example = "7") long id,
                              @Schema(example = "Bukayo Saka") String name,
                              @Schema(example = "Offence") String position,
                              @Schema(description = "His season stats and details (shirt number, age, injured...), as text") Map<String, String> stats,
                              @Schema(example = "12") Long games, @Schema(example = "5") Long goals,
                              @Schema(example = "30") Long shots) {
    }

    // ---------------------------------------------------------------- head to head

    /** A side in a past meeting. */
    public record MeetingTeam(@Schema(example = "Arsenal") String name, @Schema(example = "57") Long id) {
    }

    /** A competition by name. */
    public record NameOnly(@Schema(example = "Premier League") String name) {
    }

    /** A past meeting of the two teams. */
    public record Meeting(String utcDate, @Schema(example = "FINISHED") String status, NameOnly competition,
                          MeetingTeam homeTeam, MeetingTeam awayTeam, Score score) {
    }

    /** How many meetings there were and their goals. */
    public record Aggregates(@Schema(example = "4") Long numberOfMatches, @Schema(example = "10") Long totalGoals) {
    }

    /** Head to head: the totals and the last few meetings. */
    @Schema(description = "Head to head")
    public record HeadToHead(Aggregates aggregates, List<Meeting> matches) {
        public HeadToHead {
            matches = matches == null ? List.of() : List.copyOf(matches);
        }

        /** No meetings known. */
        public static HeadToHead none() {
            return new HeadToHead(new Aggregates(0L, null), List.of());
        }
    }

    // ---------------------------------------------------------------- teams and crests

    /** Where a team is from. */
    public record Area(@Schema(example = "England") String name) {
    }

    /** A team with its badge. */
    public record CrestTeam(@Schema(example = "57") Long id, @Schema(example = "Arsenal FC") String name,
                            @Schema(example = "Arsenal") String shortName, @Schema(example = "ARS") String tla,
                            String crest, Area area) {
    }

    /** A competition's teams with their badges; all: every saved team (match names strictly). */
    @Schema(description = "Teams with their badges")
    public record Teams(List<CrestTeam> teams,
                        @JsonInclude(JsonInclude.Include.NON_NULL)
                        @Schema(description = "Every saved team, not one competition's") Boolean all) {
        public Teams {
            teams = teams == null ? List.of() : List.copyOf(teams);
        }
    }
}
