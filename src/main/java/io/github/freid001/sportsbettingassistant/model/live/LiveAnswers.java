package io.github.freid001.sportsbettingassistant.model.live;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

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
