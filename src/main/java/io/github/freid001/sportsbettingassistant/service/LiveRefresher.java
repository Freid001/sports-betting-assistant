package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.actions.LiveRefresh;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

/**
 * Live Stats' refresh, run by {@link LiveService#tick} (under its lock): the ticked games that are on, the scores (1
 * call per competition and day), each live game's stats (1 call), the commentary in step, the snapshots at 30', HT,
 * 60', 80' and FT and the bet windows announced to the live odds. Pauses when calls run low. The last refresh's time
 * stays on LiveService (its tests set it), read and written here through it.
 */
final class LiveRefresher {

    private static final Logger log = LoggerFactory.getLogger(LiveRefresher.class);
    /** A ticked game is watched from just before kick-off until it finishes (or 3 hours after kick-off at most). */
    private static final Duration BEFORE = Duration.ofMinutes(2), AFTER = Duration.ofHours(3);

    private final LiveService live;
    private final GoalApiClient api;
    private final LiveCalls calls;   // Live Stats\' GOAL API calls, through Steward
    private final LiveState kept;
    private final LiveFixtures fixturesPart;
    private final LiveFollowing follows;
    private final LiveCommentary comments;
    private final LiveTimeline timelinePart;
    private final int reserve;
    /** Tells others (the live odds) when a timeline point is saved; null in tests without Spring. */
    private final Supplier<ApplicationEventPublisher> events;

    LiveRefresher(LiveService live, GoalApiClient api, LiveCalls calls, LiveState kept, LiveFixtures fixturesPart, LiveFollowing follows,
                  LiveCommentary comments, LiveTimeline timelinePart, int reserve, Supplier<ApplicationEventPublisher> events) {
        this.live = live;
        this.api = api;
        this.calls = calls;
        this.kept = kept;
        this.fixturesPart = fixturesPart;
        this.follows = follows;
        this.comments = comments;
        this.timelinePart = timelinePart;
        this.reserve = reserve;
        this.events = events;
    }

    /**
     * Whether a live refresh is due (Steward asks, through LiveService.staleAfter, for the day lists and stats): a
     * followed game is about to start or being played, Data Refresh is on, and the last refresh is as old as it, or a
     * kick-off is due.
     */
    boolean refreshDue(Instant now) {
        List<Map<String, Object>> on = active(now);
        return !on.isEmpty() && dueFor(on, now);
    }

    private boolean dueFor(List<Map<String, Object>> on, Instant now) {
        return live.refreshMinutes() > 0 && (live.lastRefresh == null
                || !live.lastRefresh.plus(Duration.ofMinutes(live.refreshMinutes())).isAfter(now) || kickOffDue(on, now));
    }

    /** Whether a game's stats are due (Steward asks): wanted (statsWanted) and a refresh is due. */
    boolean statsDue(String id, Instant now) {
        return statsWanted(id, now) && refreshDue(now);
    }

    /**
     * Whether a refresh reads a game's stats: it's being played, or has just finished without its final stats, and it
     * isn't a quiet half time.
     */
    boolean statsWanted(String id, Instant now) {
        Map<String, Object> f = kept.fixtures.get(id);
        if (f == null) {
            return true;   // not listed: whoever asks for it gets it
        }
        boolean playing = JsonMaps.yes(f.get("live")) && !GoalData.isOff(f);   // suspended: only the scores call, to see it restart
        boolean finishedNeedsFinal = GoalData.isFinished(f) && !(kept.stats.get(id) != null && JsonMaps.yes(kept.stats.get(id).get("final")));
        if (!playing && !finishedNeedsFinal) {
            return false;
        }
        Map<String, Object> had = kept.stats.get(id);
        if (comments.quietHalfTime(id, f, had == null ? null : Store.instant(JsonMaps.text(had.get("updatedAt"))), now)) {
            return false;   // half time: the HT window's stats are in; the scores call sees the restart
        }
        return true;
    }

    void refresh() {
        Instant now = live.clock.get();
        if (!kept.following.isEmpty()) {
            int before = kept.following.size();
            follows.resolveFollowing(now);
            if (kept.following.size() != before) {
                live.save();
            }
        }
        List<Map<String, Object>> on = active(now);
        if (on.isEmpty()) {
            return;
        }
        if (live.refreshMinutes() <= 0) {   // Data Refresh: Off
            return;
        }
        if (!dueFor(on, now)) {
            comments.due(on, now);   // the commentary keeps its own pace between refreshes
            return;
        }
        // Steward's count and reserve when there is one (always in the app); else the client's count and our reserve
        Steward steward = live.costs.steward;
        long left = steward != null ? steward.balance(GoalApiAllowance.NAME).remaining() : api.remaining();
        long spare = steward != null ? steward.balance(GoalApiAllowance.NAME).reserve() : reserve;
        int needed = (int) on.stream().map(f -> f.get("leagueId")).distinct().count() + on.size();
        if (left >= 0 && left - needed < spare) {
            comments.due(on, now);
            kept.warning = "Paused: only " + left + " GOAL API calls left today (keeping " + spare + " spare).";
            live.lastRefresh = now;
            live.save();
            return;
        }
        kept.warning = null;
        if (steward == null) {
            comments.due(on, now);
            refreshCalls(on, now);
            return;
        }
        // one live refresh, its commentary included: Steward learns what it really costs under these settings
        steward.run(new LiveRefresh(live.commentaryOn()).times(on.size(), live.costs.settings(on.size())),
                () -> {
                    comments.due(on, now);
                    refreshCalls(on, now);
                    return null;
                });
    }

    /** The calls of one live refresh (the checks before it passed). */
    private void refreshCalls(List<Map<String, Object>> on, Instant now) {
        // 1) Scores, minutes and status: one call per competition and day.
        Map<String, Map<String, Object>> before = new LinkedHashMap<>();   // each game as it was, for the timeline
        for (Map<String, Object> f : on) {
            before.put(String.valueOf(f.get("id")), kept.fixtures.get(String.valueOf(f.get("id"))));
        }
        Set<String> done = new LinkedHashSet<>();
        for (Map<String, Object> f : on) {
            String league = String.valueOf(f.get("leagueId")), date = String.valueOf(f.get("date"));
            if (done.add(league + "|" + date)) {
                try {
                    String tournament = String.valueOf(f.get("tournament"));
                    fixturesPart.loadDay(tournament, league, date);   // due: refreshDue, as Steward is told
                } catch (RuntimeException e) {
                    kept.warning = "Last refresh had errors: " + e.getMessage();
                    log.warn("GOAL API scores failed: {}", Failures.forLog(e));
                }
            }
        }
        // 2) Match stats for each ticked game that is live, plus once more when it has just finished.
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = kept.fixtures.getOrDefault(id, f0);
            if (!statsWanted(id, now)) {
                continue;
            }
            try {
                Map<String, Object> body = calls.stats(id);   // due: statsDue, as Steward is told
                Map<String, Object> s = GoalData.computeStats(body);
                s.put("minute", f.get("minute"));
                s.put("final", GoalData.isFinished(f));
                // GOAL API sometimes answers a live game with no stats at all for a refresh or two: keep the last
                // good ones (so the page doesn't go blank, and the next shots on target are counted from them)
                Map<String, Object> prev = kept.stats.get(id);
                if (GoalData.rowCount(s) == 0 && GoalData.rowCount(prev) > 0) {
                    s.put("rows", prev.get("rows"));
                    s.put("xg", prev.get("xg"));
                    s.put("stale", true);
                    log.info("GOAL API sent no stats for {} at {}': kept the last ones.", id, f.get("minute"));
                }
                @SuppressWarnings("unchecked")
                Map<String, List<Map<String, Object>>> all = (Map<String, List<Map<String, Object>>>) s.remove("allPlayers");
                timelinePart.addEvents(id, before.get(id), f, kept.stats.get(id), s, all);
                kept.stats.put(id, s);
                saveTimelinePoints(id, f, body, s);
            } catch (RuntimeException e) {
                kept.warning = "Last refresh had errors: " + e.getMessage();
                log.warn("GOAL API stats for {} failed: {}", id, Failures.forLog(e));
            }
        }
        // 3) The commentary in the same refresh as the stats, so the Timeline and Stats tabs are from the same moment:
        // a game whose commentary was read at another time (followed part way, a kick-off check) is read now, and
        // from then on both come together (same interval: no extra calls once they're in step)
        for (Map<String, Object> f0 : on) {
            String id = String.valueOf(f0.get("id"));
            Map<String, Object> f = kept.fixtures.getOrDefault(id, f0);
            if (!now.equals(kept.lastCommentary.get(id)) && !GoalData.isHalfTime(f)) {
                kept.lastCommentary.remove(id);
            }
        }
        comments.due(on, now);
        live.lastRefresh = now;
        live.save();
    }

    /** Ticked games that are about to start or being played (and not finished with final stats). */
    List<Map<String, Object>> active(Instant now) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String id : kept.tracked) {
            Map<String, Object> f = kept.fixtures.get(id);
            if (f == null) {
                continue;
            }
            Instant ko = GoalData.instant(f.get("kickoff"));
            if (ko == null || now.isBefore(ko.minus(BEFORE)) || now.isAfter(ko.plus(AFTER))) {
                continue;
            }
            if (GoalData.isStopped(f)) {
                continue;   // cancelled, postponed or abandoned: no more calls. Suspended stays on: it may restart.
            }
            if (GoalData.isStuck(f, now)) {
                continue;   // GOAL API never marked it finished: still "90+" over 2¼ hours after kick-off
            }
            Map<String, Object> s = kept.stats.get(id);
            if (GoalData.isFinished(f) && s != null && JsonMaps.yes(s.get("final"))) {
                continue;
            }
            out.add(f);
        }
        return out;
    }

    /**
     * A refresh at kick-off, not at the next Data Refresh: a ticked game whose kick-off time has passed but that's still
     * saved as not started is refreshed at once, then each minute until GOAL API marks it live (it's often a minute or
     * so late), for up to 10 minutes: 1 call for its competition each time.
     */
    boolean kickOffDue(List<Map<String, Object>> on, Instant now) {
        for (Map<String, Object> f : on) {
            Instant ko = GoalData.instant(f.get("kickoff"));
            // only the first minutes after kick-off: a game that kicks off late (or GOAL API's kick-off time is wrong)
            // goes back to the Data Refresh then, not a call a minute for hours. A new kick-off time GOAL API gives is
            // saved by each refresh, so a delayed game gets its own kick-off check at the new time.
            boolean waiting = ko != null && !now.isBefore(ko) && now.isBefore(ko.plus(LiveService.KICK_OFF_WINDOW))
                    && !JsonMaps.yes(f.get("live")) && !GoalData.isFinished(f);
            if (waiting && (live.lastRefresh == null || live.lastRefresh.isBefore(ko) || !live.lastRefresh.plus(LiveService.KICK_OFF_RETRY).isAfter(now))) {
                return true;
            }
        }
        return false;
    }

    /**
     * Saves the timeline points a game has reached, once each: 30', 60' and 80' from the stats so far,
     * HT from the first-half stats once it's past half-time, FT from the full-time stats when it's finished.
     */
    void saveTimelinePoints(String id, Map<String, Object> f, Map<String, Object> body, Map<String, Object> s) {
        Map<String, Map<String, Object>> have = kept.snapshots.getOrDefault(id, Map.of());
        Map<String, Object> match = JsonMaps.map(JsonMaps.map(body.get("data")).get("match"));
        boolean finished = GoalData.isFinished(f);
        boolean pastHalfTime = finished || String.valueOf(f.get("period")).toUpperCase().matches(".*(HALF_TIME|SECOND|2ND).*");
        List<Map<String, Object>> firstHalf = JsonMaps.maps(match.get("firstHalf"));
        boolean atTheBreak = !finished && String.valueOf(f.get("period")).toUpperCase().contains("HALF_TIME")
                || "HT".equalsIgnoreCase(String.valueOf(f.get("minute")));
        // At the break the match stats so far ARE the first half's, and GOAL API's separate first-half block can be
        // much thinner (no shots, no xG): so at the break the full stats; saved later in the 2nd half, the first-half
        // block (the full stats include the 2nd half by then). At the break a thin HT is replaced by a fuller one.
        Map<String, Object> htStats = atTheBreak ? s : firstHalf.isEmpty() ? null : GoalData.statsFromRows(firstHalf);
        boolean fuller = atTheBreak && have.containsKey("HT") && htStats != null
                && GoalData.rowCount(htStats) > GoalData.rowCount(have.get("HT"));
        if (pastHalfTime && htStats != null && f.get("htHome") != null && (!have.containsKey("HT") || fuller) && follows.followedBy(id, "HT")) {
            boolean first = !have.containsKey("HT");
            putSnapshot(id, "HT", f.get("htHome"), f.get("htAway"), htStats);
            if (atTheBreak && first) {
                announce(id, "HT", f);   // the half-time odds only if it's half-time now (not saved late in the 2nd half)
            }
        }
        if (finished && !have.containsKey("FT")) {
            putSnapshot(id, "FT", f.get("homeScore"), f.get("awayScore"), GoalData.statsFromRows(JsonMaps.maps(match.get("fullTime"))));
            fixturesPart.saveResult(id, f);
        }
        String point = MatchTimeline.pointFor(f);
        if (point != null && !kept.snapshots.getOrDefault(id, Map.of()).containsKey(point) && follows.followedBy(id, point)) {
            putSnapshot(id, point, f.get("homeScore"), f.get("awayScore"), s);
            announce(id, point, f);
        }
    }

    void announce(String id, String point, Map<String, Object> f) {
        ApplicationEventPublisher events = this.events.get();
        if (events != null) {
            events.publishEvent(new LiveService.PointSaved(id, point, JsonMaps.text(f.get("kickoff")), JsonMaps.text(f.get("home")), JsonMaps.text(f.get("away")),
                    JsonMaps.text(f.get("homeScore")) + "-" + JsonMaps.text(f.get("awayScore"))));
        }
    }

    /** One game's stats (1 call), saved as its latest stats plus HT and FT points where it's got that far. */
    void loadStats(String id, Map<String, Object> f) {
        Map<String, Object> body = calls.stats(id);
        Map<String, Object> s = GoalData.computeStats(body);
        s.put("minute", f.get("minute"));
        s.put("final", GoalData.isFinished(f));
        kept.stats.put(id, s);
        Map<String, Object> match = JsonMaps.map(JsonMaps.map(body.get("data")).get("match"));
        List<Map<String, Object>> firstHalf = JsonMaps.maps(match.get("firstHalf"));
        boolean pastHalfTime = GoalData.isFinished(f)
                || String.valueOf(f.get("period")).toUpperCase().matches(".*(HALF_TIME|SECOND|2ND).*");
        if (!firstHalf.isEmpty() && pastHalfTime && f.get("htHome") != null) {
            putSnapshot(id, "HT", f.get("htHome"), f.get("htAway"), GoalData.statsFromRows(firstHalf));
        }
        if (GoalData.isFinished(f)) {
            putSnapshot(id, "FT", f.get("homeScore"), f.get("awayScore"), GoalData.statsFromRows(JsonMaps.maps(match.get("fullTime"))));
            fixturesPart.saveResult(id, f);
        }
    }

    void putSnapshot(String id, String period, Object homeScore, Object awayScore, Map<String, Object> st) {
        Map<String, Object> snap = new LinkedHashMap<>();
        snap.put("period", period);
        snap.put("homeScore", homeScore);
        snap.put("awayScore", awayScore);
        snap.put("xg", st.get("xg"));
        snap.put("rows", st.get("rows"));
        snap.put("savedAt", Instant.now().toString());
        kept.snapshots.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(period, snap);
    }

    /** A game's snapshots in timeline order. */
    List<Map<String, Object>> snapshotList(String id) {
        Map<String, Map<String, Object>> byPeriod = kept.snapshots.getOrDefault(id, Map.of());
        List<Map<String, Object>> out = new ArrayList<>();
        for (String p : LiveService.PERIODS) {
            if (byPeriod.containsKey(p)) {
                out.add(byPeriod.get(p));
            }
        }
        return out;
    }
}
