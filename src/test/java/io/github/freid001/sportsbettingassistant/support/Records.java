package io.github.freid001.sportsbettingassistant.support;

import java.lang.reflect.RecordComponent;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

/** A record as a map of its parts by name, keeping their Java types (nested records and lists of them too). */
public final class Records {

    private Records() {
    }

    public static Map<String, Object> asMap(Record record) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (RecordComponent c : record.getClass().getRecordComponents()) {
            try {
                JsonProperty named = c.getAccessor().getAnnotation(JsonProperty.class);   // (it goes on the accessor)
                out.put(named == null || named.value().isEmpty() ? c.getName() : named.value(), part(c.getAccessor().invoke(record)));
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return out;
    }

    private static Object part(Object value) {
        if (value instanceof Record r) {
            return asMap(r);
        }
        if (value instanceof List<?> list) {
            return list.stream().map(Records::part).toList();
        }
        return value;
    }
}
