package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.Competitions;

/**
 * Reading GOAL API's answers: its field names, numbers given as text, kick-off times, badges and players' season
 * stats, turned into the shapes the tables save. Only GoalStats and its parts use these.
 */
final class GoalShapes {

    private GoalShapes() {
    }

    /** The season stats GOAL API gives for a player (the ones it filled in), for the match page's player pop-up. */
    static final List<String> PLAYER_STATS = List.of("number", "age", "isCaptain", "injured", "matchPlayed", "minutes",
            "rating", "goals", "assists", "shotsTotal", "penScored", "penMissed", "penWon", "woodworks", "keyPasses", "passes",
            "passesAccuracy", "crossesTotal", "dribbleAttempts", "dribbleSucc", "duelsTotal", "duelsWon", "tackles",
            "interceptions", "blocks", "clearances", "foulsCommitted", "dispossessed", "penCommitted", "yellowCards",
            "redCards", "substituteOut", "substitutesOnBench", "saves", "insideBoxSaves", "goalsConceded");

    /** Finished, for results: full time, after extra time or after penalties (90-minute score saved). */
    static boolean finished(String status) {
        return status != null && (status.equalsIgnoreCase("FINISHED") || status.equalsIgnoreCase("AFTER_ET")
                || status.equalsIgnoreCase("AFTER_PEN"));
    }

    static Map<String, Object> playerStats(Map<String, Object> p) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (String k : PLAYER_STATS) {
            String v = JsonMaps.text(p.get(k));
            if (v != null && !v.isBlank()) {
                out.put(k, v);
            }
        }
        String team = JsonMaps.text(JsonMaps.map(p.get("team")).get("name"));
        if (team != null) {
            out.put("filedUnder", team);   // the team GOAL API has him at (e.g. England for some internationals)
        }
        String image = JsonMaps.text(p.get("image"));
        if (image != null && image.startsWith("https://media.goal-api.com/")) {
            out.put("image", image);       // his photo on GOAL API's image server, for the player pop-up
        }
        return out;
    }

    /** A team as the tables save it: the full name from the badge ("Sheffield Wednesday"), GOAL API's as short name. */
    static Map<String, Object> team(long id, String name, String badge, String country) {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("id", id);
        t.put("name", badge == null ? name : fullName(badge, name));
        t.put("shortName", name);
        t.put("crest", badge);
        if (country != null) {
            t.put("area", Map.of("name", country));
        }
        return t;
    }

    /** GOAL API's numeric team id, or the number in its badge's file name ("3085_fulham.jpg" -> 3085). */
    static Long teamId(Object apiId, String badge) {
        Long id = whole(apiId);
        if (id != null || badge == null) {
            return id;
        }
        Matcher m = Pattern.compile("/(\\d+)_[^/]*$").matcher(badge);
        return m.find() ? Long.valueOf(m.group(1)) : null;
    }

    /** "https://.../3099_sheffield-wednesday.jpg" -> "Sheffield Wednesday" (or the given name if there is no slug). */
    static String fullName(String badge, String name) {
        String file = badge.substring(badge.lastIndexOf('/') + 1).replaceFirst("\\.[A-Za-z]+$", "");
        String slug = file.replaceFirst("^\\d+_", "");
        if (slug.isBlank() || slug.equals(file)) {
            return name;
        }
        StringBuilder out = new StringBuilder();
        for (String w : slug.split("-")) {
            if (!w.isEmpty()) {
                out.append(out.length() == 0 ? "" : " ").append(Character.toUpperCase(w.charAt(0))).append(w.substring(1));
            }
        }
        return out.length() == 0 ? name : out.toString();
    }

    /** Kick-off as "2026-11-23T20:00:00Z". */
    static String utc(Map<String, Object> m) {
        String k = JsonMaps.text(m.get("kickoffUtc"));
        try {
            if (k != null) {
                return Instant.parse(k).toString();
            }
            String date = JsonMaps.text(m.get("matchDate")), time = JsonMaps.text(m.get("matchTime"));
            return date == null ? null : date + "T" + (time != null && time.matches("\\d{2}:\\d{2}") ? time : "00:00") + ":00Z";
        } catch (RuntimeException e) {
            return null;
        }
    }

    static Map<String, Object> competition(String code) {
        Map<String, Object> c = new LinkedHashMap<>();
        c.put("name", Competitions.NAMES.getOrDefault(code, code));
        c.put("type", Competitions.type(code));
        return c;
    }

    static Map<String, Object> goals(Long home, Long away) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("home", home);
        g.put("away", away);
        return g;
    }

    static Long first(Map<String, Object> m, String key, String fallback) {
        Long v = whole(m.get(key));
        return v != null ? v : whole(m.get(fallback));
    }

    /** A whole number from GOAL API's text ("4"), or null. */
    static Long whole(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        String s = JsonMaps.text(o);
        if (s == null) {
            return null;
        }
        try {
            return Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    static String league(String code) {
        String id = Competitions.GOAL_LEAGUES.get(code);
        if (id == null) {
            throw new IllegalArgumentException("No GOAL API league for " + code);
        }
        return id;
    }

    static List<Map<String, Object>> data(Map<String, Object> body) {
        return JsonMaps.maps(body.get("data"));
    }
}
