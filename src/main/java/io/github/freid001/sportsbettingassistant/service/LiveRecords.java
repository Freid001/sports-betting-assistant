package io.github.freid001.sportsbettingassistant.service;

import java.util.List;
import java.util.Map;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;

/** The live code's saved maps as LiveAnswers' records: stat rows, players with shots, whole numbers. */
final class LiveRecords {

    private LiveRecords() {
    }

    private static String text(Map<String, Object> m, String key) {
        return JsonMaps.text(m.get(key));
    }

    static List<LiveAnswers.StatRow> rows(Object list) {
        return list == null ? null : JsonMaps.maps(list).stream()
                .map(r -> new LiveAnswers.StatRow(text(r, "label"), r.get("home"), r.get("away"))).toList();
    }

    static List<LiveAnswers.Shooter> shooters(Object list) {
        return list == null ? null : JsonMaps.maps(list).stream().map(p -> new LiveAnswers.Shooter(text(p, "name"),
                (int) JsonMaps.number(p.get("shots")), (int) JsonMaps.number(p.get("onTarget")), (int) JsonMaps.number(p.get("goals")))).toList();
    }

    static Integer whole(Map<String, Object> m, String key) {
        return m.get(key) == null ? null : (int) JsonMaps.number(m.get(key));
    }
}
