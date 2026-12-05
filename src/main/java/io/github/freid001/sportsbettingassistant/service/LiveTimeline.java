package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

/**
 * Each followed game's events: what the refreshes spot between them (goals, cards, shots on target, saves...), and
 * GOAL API's own goals, cards and substitutions, read only when they're behind the score and the stats (at most 3
 * times for the same count). Used by {@link LiveService} under its lock.
 */
final class LiveTimeline {

    private static final Logger log = LoggerFactory.getLogger(LiveTimeline.class);

    private final GoalApiClient api;
    private final LiveState kept;
    private final GoalMedia media;          // the line-ups: each side's goalkeeper, to name him on saves
    private final LiveCommentary comments;  // its moments go in the timeline too
    /** The time now: LiveService's clock (tests move it on). */
    private final Supplier<Instant> clock;

    LiveTimeline(GoalApiClient api, LiveState kept, GoalMedia media, LiveCommentary comments, Supplier<Instant> clock) {
        this.api = api;
        this.kept = kept;
        this.media = media;
        this.comments = comments;
        this.clock = clock;
    }

    /**
     * The line-ups, once, at a followed game's first refresh while it's played, whatever happened in it: the Players
     * card's line-ups (saved from this call) and each side's goalkeeper, to name him on the saves the refreshes spot.
     * Already saved (fetched on the match page, or before a restart): no call. A finished game (Post-Match): no call.
     * A failed read is a warning; the refresh carries on.
     */
    void keepLineups(String id, Map<String, Object> f) {
        if ((f != null && GoalData.isFinished(f)) || kept.keepers.containsKey(id) || !kept.keepersTried.add(id)) {
            return;
        }
        try {
            String[] gk = media.keepersFor(id);
            if (gk[0] != null || gk[1] != null) {
                kept.keepers.put(id, gk);
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API line-ups for {} failed: {}", id, e.getMessage());
        }
    }

    /** GOAL API's own feeds of match events: goals (/events), cards (/cards), substitutions (/substitutions). */
    static final List<String> PARTS = List.of("goals", "cards", "subs");
    /** How many times a feed is read for the same count (the first read, then 2 retries while a name is missing). */
    static final int TRIES = 3;
    /**
     * How long after the previous read each retry waits: the 2nd at the next refresh, the 3rd and last 5 minutes after
     * that, so GOAL API has a few minutes to name a goal, card or sub. (Full time reads all three again anyway.)
     */
    static final Duration[] RETRY_AFTER = {Duration.ZERO, Duration.ZERO, Duration.ofMinutes(5)};

    /**
     * Adds what happened since the last refresh to the game's timeline: kick-off, goals (with the scorer when a
     * player's goal count went up), yellow and red cards and penalties (the team's counts going up), shots on target
     * (a player's count going up, not counting goals), half time, second half and full time. GOAL API gives no event
     * times, so each event gets the minute of the refresh that saw it (within a minute at a 1-minute refresh).
     */
    void addEvents(String id, Map<String, Object> before, Map<String, Object> f, Map<String, Object> prevStats,
                   Map<String, Object> s, Map<String, List<Map<String, Object>>> players) {
        List<Map<String, Object>> list = kept.timeline.computeIfAbsent(id, k -> new ArrayList<>());
        Map<String, List<Map<String, Object>>> prevPlayers = kept.lastPlayers.get(id);
        if (prevPlayers == null && prevStats != null) {   // after a restart: the saved top shooters
            prevPlayers = new LinkedHashMap<>();
            prevPlayers.put("home", JsonMaps.maps(prevStats.get("homePlayers")));
            prevPlayers.put("away", JsonMaps.maps(prevStats.get("awayPlayers")));
        }
        if (players != null) {
            kept.lastPlayers.put(id, players);
        }
        List<Map<String, Object>> found = MatchTimeline.events(before, f, prevStats, s, prevPlayers, players, list);
        found.forEach(e -> e.put("source", "seen"));
        keepLineups(id, f);
        String[] gk = kept.keepers.get(id);   // a save: that side's keeper (from the line-ups)
        if (gk != null) {
            found.stream().filter(e -> "save".equals(e.get("kind")) && e.get("player") == null)
                    .forEach(e -> e.put("player", "home".equals(e.get("side")) ? gk[0] : gk[1]));
        }
        list.addAll(found);
        boolean big = found.stream().anyMatch(e -> List.of("goal", "yellow", "red", "penalty", "ft").contains(e.get("kind")));
        // GOAL API's own goals, cards and substitutions (who scored, who was booked, who came on): only the feed
        // that's behind the score and the stats, 1 call each; all three once at full time
        boolean ft = found.stream().anyMatch(e -> "ft".equals(e.get("kind")));
        boolean ht = found.stream().anyMatch(e -> "ht".equals(e.get("kind")));
        Set<String> parts = ft ? new LinkedHashSet<>(PARTS) : behind(id, f, s);
        if (ht && s != null && s.get("subs") == null) {
            parts.add("subs");   // no substitution count in the stats: read them at half time (and full time)
        }
        if (!parts.isEmpty()) {
            refreshOfficial(id, parts, false);
            kept.lastOfficial.put(id, Instant.now());
        }
    }

    /**
     * The feeds behind what the score and the stats say: fewer named goals than the score, fewer named cards than the
     * yellow and red cards, fewer named substitutions than the substitutions made. Each is read once when it falls
     * behind, again at the next refresh while it still is, and a last time 5 minutes later: at most 3 times for the
     * same count.
     */
    Set<String> behind(String id, Map<String, Object> f, Map<String, Object> s) {
        List<Map<String, Object>> list = kept.timeline.getOrDefault(id, List.of());
        Predicate<Map<String, Object>> named = e -> "api".equals(e.get("source")) && e.get("player") != null;
        int goals = GoalData.num(JsonMaps.text(f.get("homeScore"))) + GoalData.num(JsonMaps.text(f.get("awayScore")));
        int cards = statTotal(s, "Yellow cards") + statTotal(s, "Red cards");
        int subs = s == null || !(s.get("subs") instanceof List<?> l) ? 0 : l.stream().mapToInt(v -> GoalData.num(String.valueOf(v))).sum();
        Map<String, int[]> want = new LinkedHashMap<>();
        List<String> goal = List.of("goal"), card = List.of("yellow", "red"), sub = List.of("sub");
        int namedGoals = (int) list.stream().filter(named).filter(e -> goal.contains(e.get("kind"))).count();
        int namedCards = (int) list.stream().filter(named).filter(e -> card.contains(e.get("kind"))).count();
        int namedSubs = (int) list.stream().filter(named).filter(e -> sub.contains(e.get("kind"))).count();
        // also behind when the commentary has one no named event matches (same side, within 2 minutes): the stats'
        // counts can't be trusted on their own (GOAL API's cards feed names managers' cards too, which the stats
        // don't count, so a new player's card could hide behind one)
        want.put("goals", new int[] {Math.max(goals, namedGoals + unmatched(id, goal, list, named)), namedGoals});
        want.put("cards", new int[] {Math.max(cards, namedCards + unmatched(id, card, list, named)), namedCards});
        want.put("subs", new int[] {Math.max(subs, namedSubs + unmatched(id, sub, list, named)), namedSubs});
        Set<String> out = new LinkedHashSet<>();
        want.forEach((part, v) -> {
            if (v[0] > v[1]) {
                String k = id + "|" + part + "|" + v[0];
                int n = kept.tries.getOrDefault(k, 0);
                Instant now = clock.get(), last = kept.triedAt.get(k);
                if (n < TRIES && (last == null || !now.isBefore(last.plus(RETRY_AFTER[n])))) {
                    kept.tries.put(k, n + 1);
                    kept.triedAt.put(k, now);
                    out.add(part);
                }
            }
        });
        return out;
    }

    /**
     * The commentary's goals, cards or subs (by kind) that no named event of that kind matches: same side, same half,
     * within 2 minutes.
     */
    int unmatched(String id, List<String> kinds, List<Map<String, Object>> list,
                          Predicate<Map<String, Object>> named) {
        int n = 0;
        for (Map<String, Object> l : kept.commentary.getOrDefault(id, List.of())) {
            if (!kinds.contains(l.get("kind")) || l.get("side") == null || !(l.get("sec") instanceof Number num)) {
                continue;
            }
            int sec = num.intValue(), half = sec / 100_000, minute = (sec % 100_000) / 60 + 1;
            boolean found = list.stream().filter(named).filter(e -> kinds.contains(e.get("kind")) && l.get("side").equals(e.get("side")))
                    .anyMatch(e -> {
                        int o = GoalData.num(String.valueOf(e.get("order")));
                        return o / 100_000 == half && Math.abs((o % 100_000) / 100 + (o % 100) / 2 - minute) <= 2;
                    });
            if (!found) {
                n++;
            }
        }
        return n;
    }

    static int statTotal(Map<String, Object> s, String label) {
        if (s == null) {
            return 0;
        }
        for (Map<String, Object> r : JsonMaps.maps(s.get("rows"))) {
            if (label.equals(r.get("label"))) {
                return GoalData.num(JsonMaps.text(r.get("home"))) + GoalData.num(JsonMaps.text(r.get("away")));
            }
        }
        return 0;
    }

    boolean hasOfficial(String id) {
        return kept.timeline.getOrDefault(id, List.of()).stream().anyMatch(e -> "api".equals(e.get("source")));
    }

    /**
     * Swaps the goals and cards the refreshes spotted for GOAL API's own (/fixtures/{id}/events and /cards: real
     * minutes, scorers, assists, penalties). Shots on target, kick-off, HT, 2H and FT stay, and a penalty spotted
     * stays unless an official penalty goal for that side is within 5 minutes (a missed one). Returns true if it got them.
     */
    boolean refreshOfficial(String id) {
        return refreshOfficial(id, new LinkedHashSet<>(PARTS), true);
    }

    /**
     * Reads the given feeds (goals, cards, subs: 1 call each) and, withCommentary, the commentary. While a game is
     * live only the feeds behind the score and stats are read (see behind); the commentary has its own minute.
     */
    boolean refreshOfficial(String id, Set<String> parts, boolean withCommentary) {
        List<Map<String, Object>> official = new ArrayList<>();
        Set<String> kinds = new HashSet<>();
        try {
            if (parts.contains("goals")) {
                official.addAll(MatchTimeline.officialGoals(api.getJson("/fixtures/" + id + "/events", Map.of())));
                kinds.add("goal");
            }
            if (parts.contains("cards")) {
                official.addAll(MatchTimeline.officialCards(api.getJson("/fixtures/" + id + "/cards", Map.of())));
                kinds.addAll(List.of("yellow", "red"));
            }
            if (parts.contains("subs")) {
                official.addAll(MatchTimeline.officialSubs(api.getJson("/fixtures/" + id + "/substitutions", Map.of())));
                kinds.add("sub");
            }
            if (withCommentary) {
                Map<String, Object> body = api.getJson("/fixtures/" + id + "/commentary", Map.of());
                comments.keep(id, body);
                official.addAll(comments.moments(id, body));
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API events for {} failed: {}", id, e.getMessage());
            return false;
        }
        List<Map<String, Object>> list = kept.timeline.computeIfAbsent(id, k -> new ArrayList<>());
        boolean haveOfficial = !official.isEmpty();
        // what was read replaces what we had of it; the commentary's moments stay until the commentary is read again
        list.removeIf(e -> "api".equals(e.get("source")) && ("commentary".equals(e.get("info")) ? withCommentary : kinds.contains(e.get("kind"))));
        if (haveOfficial) {
            // goals and cards spotted from the counts make way for the named ones, for the feeds read that had any
            boolean goalsIn = official.stream().anyMatch(e -> "goal".equals(e.get("kind")));
            boolean cardsIn = official.stream().anyMatch(e -> List.of("yellow", "red").contains(e.get("kind")));
            list.removeIf(e -> !"api".equals(e.get("source"))
                    && ("goal".equals(e.get("kind")) && goalsIn || List.of("yellow", "red").contains(e.get("kind")) && cardsIn));
            // a penalty spotted from the team's count that the commentary names (same side, within 2')
            list.removeIf(e -> "penalty".equals(e.get("kind")) && e.get("player") == null && official.stream().anyMatch(o -> "penalty".equals(o.get("kind"))
                    && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(JsonMaps.text(o.get("elapsed"))) - GoalData.num(JsonMaps.text(e.get("elapsed")))) <= 2));
            // a shot on target spotted from the player stats that the commentary has too (same side, within 2')
            list.removeIf(e -> "shot".equals(e.get("kind")) && official.stream().anyMatch(o -> "shot".equals(o.get("kind"))
                    && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(JsonMaps.text(o.get("elapsed"))) - GoalData.num(JsonMaps.text(e.get("elapsed")))) <= 2));
            list.removeIf(e -> "penalty".equals(e.get("kind")) && official.stream().anyMatch(o -> "goal".equals(o.get("kind"))
                    && "Penalty".equalsIgnoreCase(String.valueOf(o.get("info"))) && String.valueOf(o.get("side")).equals(e.get("side"))
                    && Math.abs(GoalData.num(JsonMaps.text(o.get("elapsed"))) - GoalData.num(JsonMaps.text(e.get("elapsed")))) <= 5));
        }
        list.addAll(official);
        list.sort(Comparator.comparingInt(e -> GoalData.num(JsonMaps.text(e.get("order")))));
        return true;
    }
}
