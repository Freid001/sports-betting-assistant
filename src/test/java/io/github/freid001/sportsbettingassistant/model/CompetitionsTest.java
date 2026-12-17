package io.github.freid001.sportsbettingassistant.model;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** History's pages (100 games a page) go by each competition's real size, so its "(max)" isn't far too high. */
class CompetitionsTest {

    private static long pages(String code) {
        return Competitions.seasonGames(code) / 100 + 1;
    }

    @Test
    void eachCompetitionsSeasonAtItsRealSize() {
        assertThat(Competitions.seasonGames("PL")).as("20 clubs home and away").isEqualTo(380);
        assertThat(Competitions.seasonGames("EL1")).isEqualTo(552);
        assertThat(Competitions.seasonGames("CL")).isEqualTo(189);
        assertThat(pages("EC")).as("the Euro: 51 games").isEqualTo(1);
        assertThat(pages("WC")).as("the 48-team World Cup: 104 games").isEqualTo(2);
        assertThat(pages("UNL")).as("the Nations League: about 184").isEqualTo(2);
    }
}
