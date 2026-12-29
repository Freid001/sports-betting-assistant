package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

/**
 * Live Stats' commentary: GOAL API's commentary of each live followed game, read at the Data Refresh rate (1 call a
 * game), its moments added to the game's timeline, its lines kept for the Commentary card. Quiet at half time once
 * read. Used by {@link LiveService} under its lock.
 */
final class LiveCommentary {

    private static final Logger log = LoggerFactory.getLogger(LiveCommentary.class);

    private final GoalApiClient api;
    private final LiveCalls calls;
    private final LiveState kept;
    private final int reserve;
    /** How often it's read (LiveService.commentaryEvery: Settings' Data Refresh, if Live Commentary is on); null: off. */
    private final Supplier<Duration> every;

    LiveCommentary(GoalApiClient api, LiveCalls calls, LiveState kept, int reserve, Supplier<Duration> every) {
        this.api = api;
        this.calls = calls;
        this.kept = kept;
        this.reserve = reserve;
        this.every = every;
    }

    /**
     * Whether a live game's commentary is due (Steward asks, through LiveService.staleAfter): it's being played, Live
     * Commentary is on, it's as old as the refresh (every minute without Settings), and it isn't a quiet half time.
     */
    boolean dueNow(String id, Instant now) {
        Map<String, Object> f = kept.fixtures.get(id);
        Duration every = this.every.get();
        if (f == null || !JsonMaps.yes(f.get("live")) || every == null) {
            return false;
        }
        Instant last = kept.lastCommentary.get(id);
        if (last != null && last.plus(every).isAfter(now)) {
            return false;
        }
        return !quietHalfTime(id, f, last, now);
    }

    /** Reads the commentary of each live game in {@code on} that's due (1 call a game), unless calls are running low. */
    void due(List<Map<String, Object>> on, Instant now) {
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            if (this.every.get() == null) {
                return;   // Live Commentary: Off
            }
            if (!dueNow(id, now)) {
                continue;
            }
            long left = api.remaining();
            if (left >= 0 && left - 1 < reserve) {
                return;   // the stats refresh says so in its warning
            }
            try {
                Map<String, Object> body;
                try {
                    body = calls.commentary(id);        // due: dueNow, as Steward is told
                } finally {
                    kept.lastCommentary.put(id, now);   // tried: not again until it's due (a failure too)
                }
                keep(id, body);
                List<Map<String, Object>> moments = moments(id, body);
                List<Map<String, Object>> list = kept.timeline.computeIfAbsent(id, k -> new ArrayList<>());
                list.removeIf(e -> "commentary".equals(e.get("info")));
                list.addAll(moments);
                list.sort(Comparator.comparingInt(e -> GoalData.num(JsonMaps.text(e.get("order")))));
            } catch (RuntimeException e) {
                log.warn("GOAL API commentary for {} failed: {}", id, Failures.forLog(e));
            }
        }
    }

    /**
     * Half time, and the game was already read since it began (last: when it was last read)? Then nothing changes
     * until the second half: no calls. The first read at half time saves the HT bet window and the first half's end.
     */
    boolean quietHalfTime(String id, Map<String, Object> f, Instant last, Instant now) {
        if (!GoalData.isHalfTime(f)) {
            kept.halfTimeFrom.remove(id);
            return false;
        }
        Instant from = kept.halfTimeFrom.computeIfAbsent(id, k -> now);
        return last != null && !last.isBefore(from);
    }

    List<Map<String, Object>> moments(String id, Map<String, Object> body) {
        Map<String, Object> fx = kept.fixtures.get(id);
        return MatchTimeline.commentary(body, fx == null ? null : JsonMaps.text(fx.get("home")), fx == null ? null : JsonMaps.text(fx.get("away")));
    }

    /** 1 while the first half is being played or it's half time, else 2 (for the lines read now). */
    static int phase(Map<String, Object> f) {
        if (f == null) {
            return 2;
        }
        String period = String.valueOf(f.get("period")).toUpperCase(Locale.ROOT);
        if (GoalData.isHalfTime(f) || period.contains("FIRST") || period.contains("1ST")) {
            return 1;
        }
        if (period.contains("SECOND") || period.contains("2ND") || GoalData.isFinished(f)) {
            return 2;
        }
        int el = GoalData.num(JsonMaps.text(f.get("elapsed")));
        return JsonMaps.yes(f.get("live")) && el > 0 && el <= 45 ? 1 : 2;
    }

    void keep(String id, Map<String, Object> body) {
        Map<String, Object> fx = kept.fixtures.get(id);
        List<Map<String, Object>> lines = MatchTimeline.commentaryLines(body,
                fx == null ? null : JsonMaps.text(fx.get("home")), fx == null ? null : JsonMaps.text(fx.get("away")),
                phase(fx), kept.commentaryHalves.computeIfAbsent(id, k -> new HashMap<>()));
        if (!lines.isEmpty() || !kept.commentary.containsKey(id)) {   // an empty answer mid-game: keep what we had
            kept.commentary.put(id, lines);
            kept.commentaryAt.put(id, Instant.now());
        }
    }

    /** The Commentary card: {lines (oldest first), updatedAt, everySeconds}. No API call. */
    LiveAnswers.Commentary card(String id) {
        List<LiveAnswers.CommentaryLine> lines = kept.commentary.getOrDefault(id, List.of()).stream()
                .map(l -> new LiveAnswers.CommentaryLine(JsonMaps.text(l.get("clock")), (int) JsonMaps.number(l.get("half")),
                        JsonMaps.text(l.get("minute")), (int) JsonMaps.number(l.get("sec")), JsonMaps.text(l.get("side")),
                        JsonMaps.text(l.get("player")), JsonMaps.text(l.get("kind")), JsonMaps.text(l.get("text"))))
                .toList();
        Instant at = kept.commentaryAt.get(id);
        Duration every = this.every.get();
        return new LiveAnswers.Commentary(lines, at == null ? null : at.toString(), every == null ? 0 : every.toSeconds(), every == null);
    }

    /** Tests: the commentary as if just read (lines in MatchTimeline.commentaryLines' shape). */
    void use(String id, List<Map<String, Object>> lines) {
        kept.commentary.put(id, lines);
    }
}
