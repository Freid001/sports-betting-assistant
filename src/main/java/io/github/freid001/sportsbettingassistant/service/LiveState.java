package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.LiveRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

/**
 * What Live Stats holds in memory (the games, ticks, stats, snapshots, timelines, commentary...) and its saved copy in
 * the live tables: written after each change, read back after a restart, pruned, and emptied by Clear Data.
 * <p>
 * Not thread-safe on its own: {@link LiveService} only uses it while holding its own lock (its methods are
 * {@code synchronized}), the one lock for all of Live Stats.
 */
final class LiveState {

    private static final Logger log = LoggerFactory.getLogger(LiveState.class);
    /** How long games with snapshots are kept (other games: 1 day after kick-off). */
    private static final Duration KEEP_SNAPSHOTS = Duration.ofDays(14);

    private final GoalApiClient api;
    private final Store store;
    private final LiveRepository saved;   // the live tables (saved after each change, read back after a restart)
    private final GameRepository games;

    final Map<String, Map<String, Object>> fixtures = new LinkedHashMap<>();  // id -> game summary
    final Set<String> tracked = new LinkedHashSet<>();
    final Map<String, Map<String, Object>> stats = new LinkedHashMap<>();     // id -> latest stats
    final Map<String, Map<String, Map<String, Object>>> snapshots = new LinkedHashMap<>();  // id -> period -> snapshot
    /** What happened in each followed game, worked out refresh by refresh (goals, cards, shots on target...). */
    final Map<String, List<Map<String, Object>>> timeline = new LinkedHashMap<>();
    final Map<String, Instant> lastOfficial = new HashMap<>();   // when a game's official feeds were last read
    /**
     * The match minute a game was picked up at, if it was already being played (0: before kick-off). A bet window
     * it had already passed isn't saved: its stats and odds would be from now, not from then.
     */
    final Map<String, Integer> followedFrom = new HashMap<>();
    final Map<String, String[]> keepers = new HashMap<>();       // each game's goalkeepers [home, away]
    final Map<String, Instant> lastCommentary = new HashMap<>();
    final Set<String> keepersTried = new LinkedHashSet<>();   // line-ups read once a game (for the keepers)
    /** When each game was first seen at half time: one read of its stats and commentary then, none until the restart. */
    final Map<String, Instant> halfTimeFrom = new HashMap<>();
    /** Each game's commentary as last read: every line, for the Commentary card (kept in memory only). */
    final Map<String, List<Map<String, Object>>> commentary = new HashMap<>();
    final Map<String, Instant> commentaryAt = new HashMap<>();
    /** Every player with a shot in the last refresh (side -> players), to see who scored or hit the target since. */
    final Map<String, Map<String, List<Map<String, Object>>>> lastPlayers = new LinkedHashMap<>();
    /** Games (games.id) picked to follow before GOAL API lists them. Ticked on match day. */
    final Set<Long> following = new LinkedHashSet<>();
    /** Competition and day already looked up for followed games (so a game GOAL API doesn't list costs 1 call a day). */
    final Set<String> lookedUp = new LinkedHashSet<>();
    Instant lastList;
    String warning;
    /** Reads made per game, feed and count it was behind ("g1|goals|3" -> 2), so a missing name is retried twice. */
    final Map<String, Integer> tries = new HashMap<>();
    /** When each of those was last read. */
    final Map<String, Instant> triedAt = new HashMap<>();
    /** Each game's commentary lines seen so far and their half (see MatchTimeline.commentaryLines). */
    final Map<String, Map<String, Integer>> commentaryHalves = new HashMap<>();

    LiveState(GoalApiClient api, Store store, LiveRepository saved, GameRepository games) {
        this.api = api;
        this.store = store;
        this.saved = saved;
        this.games = games;
    }


    /** Forget games that kicked off more than a day ago (14 days for games with snapshots). */
    List<Map<String, Object>> prune() {
        Instant now = Instant.now();
        List<Map<String, Object>> gone = new ArrayList<>();
        fixtures.values().removeIf(f -> {
            Instant ko = GoalData.instant(f.get("kickoff"));
            Duration keep = snapshots.containsKey(String.valueOf(f.get("id"))) ? KEEP_SNAPSHOTS : Duration.ofDays(1);
            boolean old = ko != null && ko.isBefore(now.minus(keep));
            if (old) {
                gone.add(f);
            }
            return old;
        });
        tracked.retainAll(fixtures.keySet());
        stats.keySet().retainAll(fixtures.keySet());
        snapshots.keySet().retainAll(fixtures.keySet());
        timeline.keySet().retainAll(fixtures.keySet());
        lastPlayers.keySet().retainAll(fixtures.keySet());
        commentary.keySet().retainAll(fixtures.keySet());   // kept as long as the game's other live data
        commentaryAt.keySet().retainAll(fixtures.keySet());
        return gone;
    }

    /** Clear Data (Settings): forgets every game and its live data held here. */
    void clear() {
        fixtures.clear();
        tracked.clear();
        stats.clear();
        snapshots.clear();
        timeline.clear();
        lastOfficial.clear();
        followedFrom.clear();
        keepers.clear();
        keepersTried.clear();
        lastCommentary.clear();
        halfTimeFrom.clear();
        commentary.clear();
        commentaryAt.clear();
        commentaryHalves.clear();
        lastPlayers.clear();
        following.clear();
        lookedUp.clear();
        tries.clear();
        lastList = null;
        warning = null;
    }


    void save(Instant lastRefresh) {
        try {
            store.transaction(() -> {
                saved.clear();
                Map<String, Long> ids = new LinkedHashMap<>();
                for (String id : fixtures.keySet()) {
                    games.game(GameRepository.GOAL, id).ifPresent(g -> ids.put(id, g));
                }
                List<String> ticks = new ArrayList<>(tracked);
                for (Map<String, Object> f : fixtures.values()) {
                    String id = String.valueOf(f.get("id"));
                    if (!ids.containsKey(id)) {
                        continue;
                    }
                    int tick = ticks.indexOf(id);
                    saved.saveState(ids.get(id), f, tick < 0 ? null : tick + 1);
                }
                stats.forEach((id, st) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    saved.savePoint(game, "LIVE", GoalData.text(st, "minute"), null, null, st.get("xg"), JsonMaps.yes(st.get("final")),
                            GoalData.text(st, "updatedAt"), st.get("rows"));
                    for (String side : new String[] {"home", "away"}) {
                        int n = 0;
                        for (Map<String, Object> pl : JsonMaps.maps(st.get(side + "Players"))) {
                            saved.saveShooter(game, side, n++, pl);
                        }
                    }
                });
                snapshots.forEach((id, byPeriod) -> byPeriod.forEach((period, snap) -> {
                    Long game = ids.get(id);
                    if (game != null) {
                        saved.savePoint(game, period, null, JsonMaps.whole(snap.get("homeScore")), JsonMaps.whole(snap.get("awayScore")), snap.get("xg"),
                                null, GoalData.text(snap, "savedAt"), snap.get("rows"));
                    }
                }));
                timeline.forEach((id, list) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    int seq = 0;
                    for (Map<String, Object> e : list) {
                        saved.saveEvent(game, seq++, e);
                    }
                });
                // the commentary: its lines, and when it was last read
                commentary.forEach((id, lines) -> {
                    Long game = ids.get(id);
                    if (game == null) {
                        return;
                    }
                    int seq = 0;
                    for (Map<String, Object> l : lines) {
                        saved.saveCommentaryLine(game, seq++, l);
                    }
                    Instant read = commentaryAt.get(id);
                    if (read != null) {
                        saved.saveCommentaryRead(game, read);
                    }
                });
                saved.replaceFollowing(following);
                remember("live", lastRefresh);
                remember("live-list", lastList);
            });
        } catch (RuntimeException e) {
            log.warn("Couldn't save Live Stats: {}", Failures.forLog(e));
        }
    }


    private void remember(String name, Instant when) {
        if (when == null) {
            saved.forgetRefresh(name);
        } else {
            store.markRefreshed(name, when);
        }
    }


    /** Reads the live tables back (after a restart); returns when the last refresh was. */
    Instant load() {
        Map<Long, String> fixtureOf = new LinkedHashMap<>();   // games.id -> GOAL API's id
        for (Map<String, Object> f : saved.states()) {
            fixtureOf.put((Long) f.remove("gameId"), String.valueOf(f.get("id")));
            fixtures.put(String.valueOf(f.get("id")), f);
        }
        fixtures.values().stream().filter(f -> f.get("ticked") != null)
                .sorted(Comparator.comparingLong(f -> (Long) f.get("ticked")))
                .forEach(f -> tracked.add(String.valueOf(f.get("id"))));
        fixtures.values().forEach(f -> f.remove("ticked"));
        for (Map<String, Object> p : saved.points()) {
            long game = (Long) p.get("game");
            String id = fixtureOf.get(game), point = String.valueOf(p.get("point"));
            if (id == null) {
                continue;
            }
            List<Map<String, Object>> rows = saved.pointStats(game, point);
            if ("LIVE".equals(point)) {
                Map<String, Object> st = new LinkedHashMap<>();
                if (p.get("xg") != null) {
                    st.put("xg", p.get("xg"));
                }
                st.put("minute", p.get("minute"));
                st.put("final", p.get("final"));
                st.put("updatedAt", p.get("savedAt"));
                st.put("rows", rows);
                for (String side : new String[] {"home", "away"}) {
                    st.put(side + "Players", saved.shooters(game, side));
                }
                stats.put(id, st);
            } else {
                Map<String, Object> snap = new LinkedHashMap<>();
                snap.put("period", point);
                snap.put("homeScore", p.get("homeScore"));
                snap.put("awayScore", p.get("awayScore"));
                snap.put("xg", p.get("xg"));
                snap.put("rows", rows);
                snap.put("savedAt", p.get("savedAt"));
                snapshots.computeIfAbsent(id, k -> new LinkedHashMap<>()).put(point, snap);
            }
        }
        for (Map<String, Object> e : saved.events()) {
            String id = fixtureOf.get((Long) e.remove("game"));
            if (id != null) {
                timeline.computeIfAbsent(id, k -> new ArrayList<>()).add(e);
            }
        }
        for (Map<String, Object> l : saved.commentary()) {
            String id = fixtureOf.get((Long) l.remove("game"));
            if (id != null) {
                commentary.computeIfAbsent(id, k -> new ArrayList<>()).add(l);
            }
        }
        commentary.values().forEach(MatchTimeline::stoppageMarks);   // (lines saved before: Full time as "FT")
        saved.commentaryReads().forEach((game, at) -> {
            String id = fixtureOf.get(game);
            if (id != null) {
                commentaryAt.put(id, at);
            }
        });
        following.addAll(saved.following());
        lastList = store.refreshedAt("live-list").orElse(null);
        prune();
        return store.refreshedAt("live").orElse(null);
    }
}
