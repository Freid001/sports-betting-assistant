package io.github.freid001.sportsbettingassistant.json;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/**
 * Vendor JSON as plain maps, for the answers not read into records yet (GOAL API's, The Odds API's errors). Jackson
 * (Spring's) parses and writes it, whole numbers as Long; the readers take a value apart without throwing. Replaces
 * Quartermaster's {@code Json} (removed in 0.4.0, D21). Exit (D20): goes when the vendors' answers are read into
 * records (B21's live-records, then the stats adapters).
 */
public final class JsonMaps {

    private static final JsonMapper JSON = JsonMapper.builder().enable(DeserializationFeature.USE_LONG_FOR_INTS).build();
    private static final TypeReference<LinkedHashMap<String, Object>> MAP = new TypeReference<>() {
    };

    private JsonMaps() {
    }

    /** A JSON object as a map; damaged or missing JSON gives an empty map instead of an error. */
    public static Map<String, Object> parse(String json) {
        try {
            return json == null || json.isBlank() ? new LinkedHashMap<>() : parseOrThrow(json);
        } catch (RuntimeException e) {
            return new LinkedHashMap<>();
        }
    }

    /** A JSON object as a map; damaged JSON is an IllegalArgumentException. */
    public static Map<String, Object> parseOrThrow(String json) {
        try {
            Map<String, Object> m = JSON.readValue(json, MAP);
            return m == null ? new LinkedHashMap<>() : m;
        } catch (JacksonException e) {
            throw new IllegalArgumentException("Not a JSON object: " + e.getOriginalMessage(), e);
        }
    }

    /** Maps, lists, strings, numbers, booleans and null as JSON text. */
    public static String write(Object value) {
        return JSON.writeValueAsString(value);
    }

    /** The value as a map, or an empty one if it isn't one. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> map(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : new LinkedHashMap<>();
    }

    /** The maps in a list (anything else in it is skipped), or none if it isn't a list. */
    @SuppressWarnings("unchecked")
    public static List<Map<String, Object>> maps(Object o) {
        List<Map<String, Object>> out = new ArrayList<>();
        if (o instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
        }
        return out;
    }

    /** The value as text; null (or the text "null") stays null. */
    public static String text(Object o) {
        return o == null || "null".equals(String.valueOf(o)) ? null : String.valueOf(o);
    }

    /** A whole number, or -1 if it isn't one. */
    public static long number(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** A whole number (4, or GOAL API's text "4"), or null if it isn't one. */
    public static Long whole(Object o) {
        if (o instanceof Number n) {
            return n.longValue();
        }
        String s = text(o);
        if (s == null) {
            return null;
        }
        try {
            return Long.valueOf(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** True for true (or the text "true"). */
    public static boolean yes(Object o) {
        return o != null && "true".equals(String.valueOf(o));
    }
}
