package io.github.freid001.sportsbettingassistant.model.stats;

import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

/** The stats records: lists are copies that can't change, nothing is null where a list is expected, and the JSON is the pages' shape. */
class StatsAnswersTest {

    @Test
    void listsAreCopiedAndNeverNull() {
        List<StatsAnswers.Standing> standings = new ArrayList<>();
        StatsAnswers.Standings table = new StatsAnswers.Standings(null, null, standings);
        standings.add(new StatsAnswers.Standing("TOTAL", null));
        assertThat(table.standings()).isEmpty();                                     // a copy
        assertThatThrownBy(() -> table.standings().add(null)).isInstanceOf(UnsupportedOperationException.class);
        assertThat(new StatsAnswers.Standing("TOTAL", null).table()).isEmpty();
        assertThat(new StatsAnswers.Scorers(null, null, null).scorers()).isEmpty();
        assertThat(new StatsAnswers.HeadToHead(null, null).matches()).isEmpty();
        assertThat(new StatsAnswers.Teams(null, null).teams()).isEmpty();
    }

    @Test
    void aRowMovesToAnotherPosition() {
        var row = new StatsAnswers.TableRow(0, new StatsAnswers.TeamName(57L, "Arsenal FC", "Arsenal"), 12, 9, 1, 2, 28, 25, 10, 15);
        assertThat(row.at(1).position()).isEqualTo(1);
        assertThat(row.at(1).points()).isEqualTo(28);
    }

    @Test
    void theJsonIsWhatThePagesRead() {
        assertThat(json(StatsAnswers.HeadToHead.none())).isEqualTo("{\"aggregates\":{\"numberOfMatches\":0,\"totalGoals\":null},\"matches\":[]}");
        assertThat(json(StatsAnswers.Scorers.none())).isEqualTo("{\"competition\":null,\"scorers\":[],\"updatedAt\":null}");
        // no half time (head to head's meetings): left out; a saved table isn't "calculated": left out
        assertThat(json(new StatsAnswers.Score(new StatsAnswers.Goals(2L, 1L), null))).isEqualTo("{\"fullTime\":{\"home\":2,\"away\":1}}");
        assertThat(json(new StatsAnswers.Standings(new StatsAnswers.CompetitionName("PL", "Premier League"), null, List.of())))
                .isEqualTo("{\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\"},\"standings\":[]}");
        assertThat(json(new StatsAnswers.Teams(List.of(), true))).isEqualTo("{\"teams\":[],\"all\":true}");
    }
}
