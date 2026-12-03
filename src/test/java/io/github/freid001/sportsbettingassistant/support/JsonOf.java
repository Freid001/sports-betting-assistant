package io.github.freid001.sportsbettingassistant.support;

import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/** An answer record as the pages get it: JSON from Jackson, as Spring writes a controller's records. */
public final class JsonOf {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    private JsonOf() {
    }

    public static String json(Object value) {
        return JSON.writeValueAsString(value);
    }

    /** An answer record as the page reads it: its JSON as a map (parts left out of the JSON aren't in it). */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> jsonMap(Object value) {
        return JSON.convertValue(value, Map.class);
    }
}
