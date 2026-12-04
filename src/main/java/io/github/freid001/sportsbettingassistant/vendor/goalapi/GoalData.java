package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;

/**
 * Reading GOAL API's answers for a live game: a fixture's summary (score, minute, status, stoppage time), its match
 * stats (our rows, the xG estimate, who had shots) and small helpers for its loosely typed numbers and text.
 * Pure functions: no calls, no state (LiveService does the calls and keeps the state).
 */
public final class GoalData {

    private GoalData() {
    }

    static final double XG_INSIDE = 0.12, XG_OUTSIDE = 0.035, XG_PENALTY = 0.76;
    /** When each game's half first sat at 45' / 90' ("id:45"), for working out stoppage time GOAL API doesn't send. */
    private static final Map<String, Instant> AT_FULL_MINUTE = new ConcurrentHashMap<>();

    static double round2(double d) {
        return Math.round(d * 100) / 100.0;
    }

    public static int rowCount(Map<String, Object> st) {
        return st == null || !(st.get("rows") instanceof List<?> rows) ? 0 : rows.size();
    }

    public static boolean isFinished(Map<String, Object> f) {
        String st = String.valueOf(f.get("status")).toUpperCase();
        return st.startsWith("FINISH") || st.equals("FT") || st.equals("AET") || st.equals("AFTER_PENALTIES");
    }

    /** Half time (GOAL API: status / period HALF_TIME, minute "Half Time" or "HT"). */
    public static boolean isHalfTime(Map<String, Object> f) {
        String st = (f.get("status") + " " + f.get("period")).toUpperCase(Locale.ROOT);
        String min = String.valueOf(f.get("minute")).trim();
        return st.contains("HALF_TIME") || st.contains("HALFTIME") || min.equalsIgnoreCase("HT") || min.equalsIgnoreCase("Half Time");
    }

    /**
     * GOAL API still says live at 90+ long after the game must have ended (it never marked it finished: Barnsley v
     * Wycombe, 1 Dec, "90+" at 22:12 after a 19:45 kick-off): second half (not extra time), 90 minutes or more, over
     * 2¼ hours since kick-off. Not refreshed any more (no more calls).
     */
    public static boolean isStuck(Map<String, Object> f, Instant now) {
        if (!JsonMaps.yes(f.get("live")) || isFinished(f)) {
            return false;
        }
        Instant ko = instant(f.get("kickoff"));
        String period = String.valueOf(f.get("period")).toUpperCase(Locale.ROOT);
        return ko != null && period.contains("SECOND") && !period.contains("EXTRA") && !period.contains("PENALT") && num(JsonMaps.text(f.get("elapsed"))) >= 90
                && now.isAfter(ko.plus(Duration.ofMinutes(135)));
    }

    /** Not being played: cancelled, postponed or abandoned (for good), or suspended / interrupted (may restart). */
    public static boolean isOff(Map<String, Object> f) {
        return isStopped(f) || isPaused(f);
    }

    /** Called off for good: cancelled, postponed or abandoned. Nothing more to refresh. */
    public static boolean isStopped(Map<String, Object> f) {
        String st = String.valueOf(f.get("status")).toUpperCase();
        return st.contains("CANCEL") || st.contains("POSTPON") || st.contains("ABANDON");
    }

    /** Stopped part way but may restart (fog, floodlights, a medical emergency): suspended or interrupted. */
    static boolean isPaused(Map<String, Object> f) {
        String st = String.valueOf(f.get("status")).toUpperCase();
        return st.contains("SUSPEND") || st.contains("INTERRUPT");
    }

    /** The fixtures in a GOAL API answer ({"data": [...]}). */
    public static List<Map<String, Object>> list(Map<String, Object> body) {
        return JsonMaps.maps(body.get("data"));
    }

    /** The parts of a GOAL API fixture we use. */
    public static Map<String, Object> summary(Map<String, Object> f, String tournament) {
        Map<String, Object> s = new LinkedHashMap<>() {
            @Override
            public Object put(String k, Object v) {   // the JSON parser gives null as the text "null"
                return super.put(k, "null".equals(v) ? null : v);
            }
        };
        s.put("id", f.get("id"));
        s.put("tournament", tournament);
        s.put("leagueId", f.get("leagueId"));
        s.put("date", f.get("matchDate"));
        s.put("kickoff", f.get("kickoffUtc"));
        s.put("home", f.get("homeTeamName"));
        s.put("away", f.get("awayTeamName"));
        s.put("homeTeamGoalId", f.get("homeTeamId"));   // GOAL API's team ids: the teams, exactly (see Games)
        s.put("awayTeamGoalId", f.get("awayTeamId"));
        s.put("homeScore", f.get("homeTeamScore"));
        s.put("awayScore", f.get("awayTeamScore"));
        s.put("status", f.get("matchStatus"));
        s.put("live", "1".equals(String.valueOf(f.get("matchLive"))) || playing(f));
        s.put("minute", f.get("matchMinute"));      // "6", "HT", "Not Started"...
        s.put("elapsed", f.get("matchElapsed"));
        s.put("extra", f.get("matchExtra"));
        s.put("period", f.get("matchPeriod"));
        s.put("htHome", f.get("homeTeamHalftimeScore"));
        s.put("htAway", f.get("awayTeamHalftimeScore"));
        s.put("updatedAt", Instant.now().toString());
        stoppage(s, Instant.now());
        return s;
    }

    /**
     * Stoppage time: GOAL API stays at 45 / 90 with no added minutes (seen at 94' of Doncaster v Huddersfield,
     * 26 Nov), so a half still at 45' or 90' gets "extra" = whole minutes since we first saw it there: 90+4'.
     * GOAL API's own added minutes win when it sends them.
     */
    public static void stoppage(Map<String, Object> s, Instant now) {
        Object extra = s.get("extra");
        if (extra != null && !String.valueOf(extra).isBlank() && !"0".equals(String.valueOf(extra).trim())) {
            return;
        }
        String period = String.valueOf(s.get("period")).toUpperCase(Locale.ROOT);
        int e;
        try {
            e = Integer.parseInt(String.valueOf(s.get("elapsed")).trim());
        } catch (NumberFormatException x) {
            return;
        }
        boolean full = (e == 45 && period.contains("FIRST")) || (e == 90 && period.contains("SECOND"));
        if (!full || !Boolean.TRUE.equals(s.get("live"))) {
            return;
        }
        Instant first = AT_FULL_MINUTE.computeIfAbsent(s.get("id") + ":" + e, k -> now);
        long mins = Duration.between(first, now).toMinutes();
        if (mins >= 1) {
            s.put("extra", String.valueOf(mins));
        }
    }

    /**
     * Being played, going by its status and period: GOAL API's matchLive flag can still say 0 after kick-off
     * (seen at 1' of Doncaster v Huddersfield, 26 Nov), which stopped the stats being fetched.
     */
    public static boolean playing(Map<String, Object> f) {
        String status = String.valueOf(f.get("matchStatus")).toUpperCase(Locale.ROOT);
        String period = String.valueOf(f.get("matchPeriod")).toUpperCase(Locale.ROOT);
        if (status.startsWith("FINISH") || status.startsWith("FT") || status.contains("CANCEL") || status.contains("POSTPON")
                || status.contains("ABANDON") || status.contains("SUSPEND") || status.contains("INTERRUPT")
                || status.equals("SCHEDULED") || status.equals("NOT_STARTED")) {
            return false;
        }
        return status.contains("LIVE") || status.contains("PLAY") || status.contains("HALF")
                || period.contains("HALF") || period.contains("EXTRA") || period.contains("PENALT");
    }

    /** Team stats in a fixed order, xG estimate first, plus each side's players with shots. */
    public static Map<String, Object> computeStats(Map<String, Object> body) {
        Map<String, Object> data = JsonMaps.map(body.get("data"));
        Map<String, Object> match = JsonMaps.map(data.get("match"));
        Map<String, Object> out = statsFromRows(JsonMaps.maps(match.get("fullTime")));
        Map<String, Object> players = JsonMaps.map(data.get("players"));
        logPlayerFields(players);
        out.put("homePlayers", shooters(players.get("home")));
        out.put("awayPlayers", shooters(players.get("away")));
        Map<String, List<Map<String, Object>>> all = new LinkedHashMap<>();
        all.put("home", allShooters(players.get("home")));
        all.put("away", allShooters(players.get("away")));
        out.put("allPlayers", all);   // taken out again by refresh(): only for the timeline
        out.put("updatedAt", Instant.now().toString());
        return out;
    }

    /** One period's GOAL API stat rows -> our rows (xG estimate first) and xG. */
    public static Map<String, Object> statsFromRows(List<Map<String, Object>> apiRows) {
        Map<String, String[]> byType = new LinkedHashMap<>();
        for (Map<String, Object> row : apiRows) {
            String home = JsonMaps.text(row.get("home")), away = JsonMaps.text(row.get("away"));
            if (blank(home) && blank(away)) {
                continue;   // GOAL API lists some stats with no numbers yet (shots early on): not shown, and no xG of 0.00 from them
            }
            byType.putIfAbsent(String.valueOf(row.get("type")), new String[] {home, away});
        }
        List<Map<String, Object>> rows = new ArrayList<>();
        Map<String, Object> out = new LinkedHashMap<>();
        double[] xg = xg(byType);
        if (xg != null) {
            rows.add(row("xG (est.)", String.format(Locale.ROOT, "%.2f", xg[0]), String.format(Locale.ROOT, "%.2f", xg[1])));
            out.put("xg", List.of(round2(xg[0]), round2(xg[1])));
        }
        String[][] order = {
            {"Shots Total", "Shots"}, {"Shots On Goal", "Shots on target"}, {"Shots Inside Box", "Shots inside box"},
            {"Dangerous Attacks", "Dangerous attacks"}, {"Corners", "Corners"}, {"Ball Possession", "Possession"},
            {"Attacks", "Attacks"}, {"Yellow Cards", "Yellow cards"}, {"Red Cards", "Red cards"},
            {"Penalty", "Penalties"}, {"Fouls", "Fouls"}, {"Offsides", "Offsides"}, {"Saves", "Saves"}};
        for (String[] o : order) {
            String[] v = byType.get(o[0]);
            if (v != null) {
                rows.add(row(o[1], v[0], v[1]));
            }
        }
        // substitutions made (not shown): when it goes up, the substitutions feed is read for the names
        String[] subs = byType.containsKey("Substitution") ? byType.get("Substitution") : byType.get("Substitutions");
        if (subs != null) {
            out.put("subs", List.of(num(subs[0]), num(subs[1])));
        }
        out.put("rows", rows);
        return out;
    }

    private static boolean blank(String v) {
        return v == null || v.isBlank() || "null".equals(v);
    }

    /** xG estimate per side from shot counts, or null if GOAL API has no shot split yet. */
    public static double[] xg(Map<String, String[]> byType) {
        String[] in = byType.get("Shots Inside Box"), outside = byType.get("Shots Outside Box"), pen = byType.get("Penalty");
        if (in == null && outside == null) {
            return null;
        }
        double[] r = new double[2];
        for (int i = 0; i < 2; i++) {
            int pens = pen == null ? 0 : num(pen[i]);
            int inside = in == null ? 0 : num(in[i]);
            int out = outside == null ? 0 : num(outside[i]);
            r[i] = Math.max(0, inside - pens) * XG_INSIDE + out * XG_OUTSIDE + pens * XG_PENALTY;
        }
        return r;
    }

    /** Players who have had a shot, most shots on target first (top 5). */
    /** Every player with a shot: name, shots, onTarget, goals (unsorted, not cut to 5). */
    static List<Map<String, Object>> allShooters(Object list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : JsonMaps.maps(list)) {
            int shots = num(JsonMaps.text(p.get("shotsTotal"))), goals = num(JsonMaps.text(p.get("goals")));
            if (shots > 0 || goals > 0) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", p.get("playerName"));
                m.put("shots", shots);
                m.put("onTarget", num(JsonMaps.text(p.get("shotsOnGoal"))));
                m.put("goals", goals);
                out.add(m);
            }
        }
        return out;
    }

    private static final Logger log = LoggerFactory.getLogger(GoalData.class);
    private static final AtomicBoolean playerFieldsLogged = new AtomicBoolean();

    /**
     * Once a run: what GOAL API's stats give per player (one player's fields and values), to see what else the player
     * pop-up's Match tab could show (fouls, tackles...). We only read shots, shots on target and goals so far.
     */
    static void logPlayerFields(Map<String, Object> players) {
        List<Map<String, Object>> home = JsonMaps.maps(players.get("home"));
        if (!home.isEmpty() && playerFieldsLogged.compareAndSet(false, true)) {
            log.info("GOAL API stats: each player has {}", home.get(0));
        }
    }

    public static List<Map<String, Object>> shooters(Object list) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> p : JsonMaps.maps(list)) {
            if (num(JsonMaps.text(p.get("shotsTotal"))) > 0) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("name", p.get("playerName"));
                m.put("shots", num(JsonMaps.text(p.get("shotsTotal"))));
                m.put("onTarget", num(JsonMaps.text(p.get("shotsOnGoal"))));
                m.put("goals", num(JsonMaps.text(p.get("goals"))));
                out.add(m);
            }
        }
        out.sort(Comparator.<Map<String, Object>>comparingInt(m -> -(int) m.get("onTarget"))
                .thenComparingInt(m -> -(int) m.get("shots")));
        return out;   // everyone with a shot (the player shots card shows the top 5; each player's pop-up his own)
    }

    public static Map<String, Object> row(String label, String home, String away) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("home", home);
        m.put("away", away);
        return m;
    }

    public static int num(String s) {
        try {
            return s == null ? 0 : (int) Math.round(Double.parseDouble(s.replace("%", "").trim()));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    public static Instant instant(Object o) {
        try {
            return o == null ? null : Instant.parse(String.valueOf(o));
        } catch (RuntimeException e) {
            return null;
        }
    }

    public static String text(Map<String, Object> m, String key) {
        return JsonMaps.text(m.get(key));
    }
}
