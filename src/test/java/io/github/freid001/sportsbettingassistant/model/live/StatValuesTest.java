package io.github.freid001.sportsbettingassistant.model.live;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class StatValuesTest {

    @Test
    void aStatReadAndWrittenAsThePagesShowIt() {
        assertThat(StatValues.number("56%")).isEqualTo(56.0);
        assertThat(StatValues.number(" ")).isNull();
        assertThat(StatValues.text("Possession", 56.0, "%")).isEqualTo("56%");
        assertThat(StatValues.text("xG", 1.234, null)).isEqualTo("1.23");
        assertThat(StatValues.text("Shots", 7.0, null)).isEqualTo("7");
    }
}
