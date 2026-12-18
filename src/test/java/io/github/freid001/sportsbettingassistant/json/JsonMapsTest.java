package io.github.freid001.sportsbettingassistant.json;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** Vendor JSON as maps, through Jackson: what Quartermaster's Json did (D21), so the readers behave as before. */
class JsonMapsTest {

    @Test
    void wholeNumbersAreLongAndEscapesAreRead() {
        Map<String, Object> m = JsonMaps.parse("{\"id\":7,\"xg\":1.25,\"team\":\"Atl\\u00e9tico\",\"live\":true,\"x\":null}");
        assertThat(m.get("id")).isEqualTo(7L);                     // as before (Spring's basic parser): Long
        assertThat(m.get("xg")).isEqualTo(1.25);
        assertThat(m.get("team")).isEqualTo("Atlético");
        assertThat(JsonMaps.yes(m.get("live"))).isTrue();
        assertThat(JsonMaps.text(m.get("x"))).isNull();
        assertThat(m).containsKey("x");
    }

    @Test
    void damagedJsonIsAnEmptyMapOrAnError() {
        assertThat(JsonMaps.parse("{not json")).isEmpty();
        assertThat(JsonMaps.parse(null)).isEmpty();
        assertThat(JsonMaps.parse("")).isEmpty();
        assertThatThrownBy(() -> JsonMaps.parseOrThrow("{not json")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theReadersNeverThrow() {
        assertThat(JsonMaps.map("text")).isEmpty();
        assertThat(JsonMaps.maps(List.of(Map.of("a", 1), "skip"))).hasSize(1);
        assertThat(JsonMaps.maps(null)).isEmpty();
        assertThat(JsonMaps.number("12")).isEqualTo(12L);
        assertThat(JsonMaps.number("twelve")).isEqualTo(-1L);
        assertThat(JsonMaps.text("null")).isNull();
        assertThat(JsonMaps.yes("false")).isFalse();
    }

    @Test
    void writingGivesJson() {
        assertThat(JsonMaps.write(Map.of("squad", List.of(Map.of("name", "Saka"))))).isEqualTo("{\"squad\":[{\"name\":\"Saka\"}]}");
    }

    @Test
    void oneWholeNumberReaderForTheApp() {
        assertThat(JsonMaps.whole(4)).isEqualTo(4L);
        assertThat(JsonMaps.whole(" 12 ")).as("GOAL API's text").isEqualTo(12L);
        assertThat(JsonMaps.whole("")).isNull();
        assertThat(JsonMaps.whole("null")).isNull();
        assertThat(JsonMaps.whole("2.5")).isNull();
    }
}
