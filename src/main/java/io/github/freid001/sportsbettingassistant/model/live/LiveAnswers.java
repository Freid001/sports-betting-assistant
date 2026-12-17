package io.github.freid001.sportsbettingassistant.model.live;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;

/**
 * What the Live Stats endpoints answer, as records (B21's live-records, done a group at a time). A part that doesn't
 * apply is left out of the JSON, as it was when these were maps.
 */
public final class LiveAnswers {

    private LiveAnswers() {
    }

    // ---------------------------------------------------------------- line-ups

    /** A player in a line-up. */
    public record LineupPlayer(@Schema(description = "home or away", example = "home") String side,
                               @Schema(description = "start or sub", example = "start") String role,
                               @Schema(example = "David Raya") String name,
                               @Schema(example = "22") String number,
                               @Schema(example = "Goalkeeper") String position) {
    }

    /**
     * A game's line-ups: the players once announced; before that, from when they can be asked for, when they were last
     * looked for, and what asking costs. answer: the start of GOAL API's answer when none could be read from it.
     */
    @Schema(description = "A game's line-ups")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Lineups(@Schema(description = "They're out") boolean announced,
                          List<LineupPlayer> players,
                          @Schema(description = "When they can be asked for (ISO-8601 UTC)") String from,
                          @Schema(description = "When they were last looked for") String checkedAt,
                          @Schema(description = "GOAL API calls asking costs", example = "1") Integer calls,
                          @Schema(description = "GOAL API's answer, when no players could be read from it") String answer) {

        /** The same, with GOAL API's answer added. */
        public Lineups withAnswer(String said) {
            return new Lineups(announced, players, from, checkedAt, calls, said);
        }
    }

    // ---------------------------------------------------------------- highlights

    /** A finished game's highlights video, or when it was last looked for if none came. */
    @Schema(description = "A finished game's highlights")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Highlights(@Schema(example = "https://www.youtube.com/embed/abc") String url,
                             @Schema(example = "Arsenal 2-1 Chelsea") String title,
                             @Schema(description = "Looked for then, none came") String checkedAt) {

        public static final Highlights NONE = new Highlights(null, null, null);
    }

    // ---------------------------------------------------------------- the followed games

    /** GOAL API calls as it last said them (all null until it has). */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record CallsUsage(@Schema(example = "1000") String limit, @Schema(example = "973") String remaining,
                             @Schema(description = "When the allowance starts again") String reset,
                             @Schema(description = "When GOAL API last said") String checkedAt) {
    }

    /** What following one more game for a whole match costs (Steward's learnt cost), what's left, and how many fit. */
    @Schema(description = "An estimate: a whole match's cost in GOAL API calls (the average of the last live refreshes "
            + "under these settings once there are 3, else 3 calls a game with commentary, 2 without), and how many more "
            + "fit today. Goals, cards and subs make a real match cost more or less.")
    public record MatchCost(@Schema(description = "Estimated calls a match", example = "72") long each,
                            @Schema(description = "Calls left today above the spare calls (exact: the API's count)", example = "262") long left,
                            @Schema(description = "Estimated number of whole matches that fit", example = "3") long more,
                            @Schema(description = "Estimated calls a data refresh of one game (Steward's likely cost)", example = "3") long refresh) {
    }

    /** A game followed from its match page: our game, its odds event, competition, kick-off and teams. */
    public record Following(@Schema(example = "60") Long gameId, String eventId,
                            @Schema(example = "epl") String tournament, String kickoff,
                            @Schema(example = "Arsenal") String home, @Schema(example = "Chelsea") String away) {
    }

    /**
     * One of today's games, as GOAL API lists it (its values as text, as it sends them), with whether stats are saved
     * for it, its odds event and our game id. A part GOAL API didn't give is left out.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LiveFixture(@Schema(description = "GOAL API's fixture id") String id,
                              @Schema(example = "epl") String tournament, String leagueId,
                              @Schema(example = "2026-11-21") String date,
                              @Schema(description = "ISO-8601 UTC") String kickoff,
                              @Schema(example = "Arsenal") String home, @Schema(example = "Chelsea") String away,
                              String homeTeamGoalId, String awayTeamGoalId,
                              @Schema(example = "1") String homeScore, @Schema(example = "0") String awayScore,
                              @Schema(example = "LIVE") String status, boolean live,
                              @Schema(description = "\"6\", \"HT\", \"Not Started\"...") String minute,
                              String elapsed, String extra, String period, String htHome, String htAway,
                              String updatedAt,
                              @Schema(description = "Stats are saved for it") boolean saved,
                              @Schema(description = "Its odds event, if matched") String eventId,
                              @Schema(description = "Our game id (the pages' id)") Long gameId) {
    }

    /** Live Stats now: settings, GOAL API calls, the last refresh, and the games ticked, followed and listed today. */
    @Schema(description = "Live Stats now")
    public record LiveState(@Schema(description = "A GOAL API key is saved") boolean configured,
                            @Schema(example = "2") int refreshMinutes,
                            @Schema(example = "20") int maxGames,
                            @Schema(example = "50") int reserveCalls,
                            CallsUsage usage,
                            @Schema(description = "When games were last refreshed") String lastRefresh,
                            @Schema(description = "When today's games were last loaded") String listedAt,
                            @Schema(description = "A ticked game is being refreshed") boolean watching,
                            String warning,
                            @Schema(description = "Ticked games (GOAL API fixture ids)") List<String> tracked,
                            List<Following> following,
                            @Schema(description = "Today's games, by kick-off") List<LiveFixture> fixtures,
                            @Schema(description = "An estimate of a whole match's GOAL API calls and how many more fit today (null: not known)")
                            MatchCost matchCost) {
        public LiveState {
            tracked = tracked == null ? List.of() : List.copyOf(tracked);
            following = following == null ? List.of() : List.copyOf(following);
            fixtures = fixtures == null ? List.of() : List.copyOf(fixtures);
        }
    }

    // ---------------------------------------------------------------- a game's live stats

    /** One stat row: its label and each side's value (as GOAL API gave it, or as saved). */
    public record StatRow(@Schema(example = "Shots on target") String label,
                          @Schema(example = "5") Object home, @Schema(example = "2") Object away) {
    }

    /** A player who has had a shot. */
    public record Shooter(@Schema(example = "Bukayo Saka") String name, @Schema(example = "4") int shots,
                          @Schema(example = "2") int onTarget, @Schema(example = "1") int goals) {
    }

    /**
     * A game's latest stats: the rows (xG estimate first), xG and substitutions per side, the players with shots, the
     * minute, whether they're the final ones, and stale when GOAL API sent none and the last ones are kept.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LiveStats(List<StatRow> rows,
                            @Schema(description = "[home, away]") Object xg,
                            @Schema(description = "[home, away]") Object subs,
                            List<Shooter> homePlayers, List<Shooter> awayPlayers,
                            String updatedAt, Object minute,
                            @JsonProperty("final") @Schema(description = "The final stats") Object fin,
                            @Schema(description = "GOAL API sent none: the last ones kept") Boolean stale) {
    }

    /** The stats saved at a point in the game (30', HT, 60', 80', FT) with the score then. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Snapshot(@Schema(example = "HT") String period, Object homeScore, Object awayScore,
                           @Schema(description = "[home, away]") Object xg, List<StatRow> rows, String savedAt) {
    }

    /**
     * A moment in the game's timeline (goal, card, sub, kick-off, a commentary moment...): which side, who, the score
     * then, the minute shown, and keys that order it; source: api (GOAL API's feed), seen (worked out from the stats).
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TimelineEvent(@Schema(example = "goal") String kind, @Schema(example = "home") String side,
                                String player, String assist, String info, @Schema(example = "1–0") String score,
                                @Schema(example = "23'") String minute, Integer half, Integer elapsed, Long order,
                                @Schema(example = "api") String source, String at, String clock, Integer sec) {
    }

    /** A game's live stats: its fixture, whether it's ticked, its latest stats, its saved points and its timeline. */
    @Schema(description = "A game's live stats")
    public record LiveMatch(@Schema(description = "null: a game GOAL API hasn't listed") LiveFixture fixture,
                            boolean tracked, LiveStats stats, List<Snapshot> snapshots, List<TimelineEvent> events,
                            String lastRefresh, @Schema(example = "2") int refreshMinutes) {
        public LiveMatch {
            snapshots = snapshots == null ? List.of() : List.copyOf(snapshots);
            events = events == null ? List.of() : List.copyOf(events);
        }
    }

    // ---------------------------------------------------------------- post-match

    /** Post-match stats for many finished games: loaded now, already saved, not found (by name), GOAL API calls spent. */
    @Schema(description = "Post-match stats loaded")
    public record PostMatchDone(@Schema(example = "3") int loaded, @Schema(example = "1") int skipped,
                                @Schema(example = "[\"Arsenal v Chelsea\"]") List<String> missing,
                                @Schema(example = "4") int calls) {
        public PostMatchDone {
            missing = missing == null ? List.of() : List.copyOf(missing);
        }
    }

    // ---------------------------------------------------------------- commentary

    /** One commentary line: the clock, which half, the minute shown, an order key, the side, the player, the kind. */
    public record CommentaryLine(@Schema(example = "23:14") String clock,
                                 @Schema(example = "1") int half,
                                 @Schema(example = "24'") String minute,
                                 @Schema(description = "Sorts the lines: half x 100,000 + seconds") int sec,
                                 @Schema(description = "home or away (null: neither)", example = "home") String side,
                                 @Schema(example = "Bukayo Saka") String player,
                                 @Schema(description = "goal, card, corner, shot... or other", example = "shot") String kind,
                                 @Schema(example = "Shot on target") String text) {
    }

    /** The Commentary card: the lines (oldest first), when last read, how often it's read (off: not at all). */
    @Schema(description = "A game's commentary")
    public record Commentary(List<CommentaryLine> lines,
                             @Schema(description = "When last read (null: never)") String updatedAt,
                             @Schema(example = "60") long everySeconds,
                             @Schema(description = "Commentary is off in Settings") boolean off) {
        public Commentary {
            lines = lines == null ? List.of() : List.copyOf(lines);
        }
    }

    // ---------------------------------------------------------------- BBC

    /** Whether BBC has the game on radio or TV: where, or how often it was checked and whether that's given up. */
    @Schema(description = "BBC coverage of a game")
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record BbcCoverage(@Schema(description = "BBC's page for it") String url,
                              @Schema(example = "BBC Radio 5 Live") String station,
                              @Schema(description = "radio or tv", example = "radio") String kind,
                              @Schema(description = "Checks so far, none found") Integer checks,
                              String checkedAt,
                              @Schema(description = "Given up looking") Boolean done) {

        public static final BbcCoverage NONE = new BbcCoverage(null, null, null, null, null, null);
    }
}
