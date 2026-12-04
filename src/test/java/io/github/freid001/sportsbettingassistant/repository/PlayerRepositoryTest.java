package io.github.freid001.sportsbettingassistant.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.StatsJson;

/** One identity per player: GOAL API's squad id and its scorer id for him point at one player. */
class PlayerRepositoryTest {

    @TempDir
    Path tmp;
    Store store;
    FootballRepository tables;
    PlayerRepository players;

    @BeforeEach
    void setUp() {
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        players = new PlayerRepository(store);
        Db.update(store, "INSERT INTO teams (id, name) VALUES (61, 'Chelsea'), (58, 'Aston Villa')");
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void aScorerAndHisSquadEntryAreOnePlayerThoughGoalApiNumbersThemDifferently() {
        // a scorer table's playerKey is GOAL API's player id: the same as his squad entry's apiId (whatever the name says)
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":2465174313,\"name\":\"Cole Palmer\"},\"team\":{\"id\":61},\"goals\":8},"
                + "{\"player\":{\"id\":3973598339,\"name\":\"N. Jackson\"},\"team\":{\"id\":61},\"goals\":5}]}");
        tables.saveSquad(61, "{\"squad\":[{\"id\":3973598339,\"name\":\"Nicolas Jackson\",\"position\":\"Forwards\","
                + "\"stats\":{\"matchPlayed\":\"12\",\"goals\":\"5\",\"shotsTotal\":\"30\",\"rating\":\"7.25\",\"number\":\"15\","
                + "\"injured\":\"No\",\"isCaptain\":\"false\",\"age\":\"24\"}}]}");

        long jackson = players.player(PlayerRepository.GOAL_SCORER, "3973598339").orElseThrow();
        assertThat(players.player(PlayerRepository.GOAL, "3973598339")).contains(jackson);              // "N. Jackson" = "Nicolas Jackson"
        assertThat(Db.query(store, "SELECT COUNT(*) FROM players", rs -> rs.getInt(1))).containsExactly(2);
        String squad = StatsJson.squadJson(tables, 61).orElseThrow();
        assertThat(squad).contains("\"id\":" + jackson + ",\"name\":\"Nicolas Jackson\",\"position\":\"Forwards\"")
                .contains("\"number\":\"15\"").contains("\"age\":\"24\"").contains("\"isCaptain\":\"false\"").contains("\"injured\":\"No\"")
                .contains("\"matchPlayed\":\"12\"").contains("\"rating\":\"7.25\"")
                .contains("\"games\":12,\"goals\":5,\"shots\":30");
        assertThat(Db.query(store, "SELECT stat FROM player_season_stats ORDER BY stat", rs -> rs.getString(1)))
                .containsExactly("goals", "matchPlayed", "rating", "shotsTotal");               // numbers only, one row each
        assertThat(StatsJson.scorersJson(tables, "PL").orElseThrow()).contains("\"player\":{\"id\":" + jackson + ",\"name\":\"Nicolas Jackson\"");
    }

    @Test
    void aScorerMissingFromHisSquadIsLookedUpOnceAndThenBelongsToIt() {
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":900,\"name\":\"Morgan Rogers\"},\"team\":{\"id\":58},\"goals\":5}]}");
        tables.saveSquad(58, "{\"squad\":[{\"id\":100,\"name\":\"Ollie Watkins\"}]}");
        assertThat(tables.scorersMissingFromSquads(List.of(58L))).singleElement()
                .satisfies(m -> assertThat(m).containsEntry("name", "Morgan Rogers").containsEntry("teamName", "Aston Villa")
                        .containsEntry("apiId", "900"));   // his GOAL API id: the look-up takes only the result with it

        // found under England: who he is, not England's numbers (GoalStats.findPlayer keeps only these)
        tables.addToSquad(58, "Morgan Rogers", Map.of("id", 900, "position", "Midfielders",
                "stats", Map.of("filedUnder", "England", "age", "23")));
        assertThat(tables.scorersMissingFromSquads(List.of(58L))).isEmpty();
        long rogers = players.player(PlayerRepository.GOAL_SCORER, "900").orElseThrow();
        assertThat(players.player(PlayerRepository.GOAL, "900")).contains(rogers);
        assertThat(StatsJson.squadJson(tables, 58).orElseThrow()).contains("\"id\":" + rogers + ",\"name\":\"Morgan Rogers\",\"position\":\"Midfielders\"")
                .contains("\"filedUnder\":\"England\"");

        tables.saveSquad(58, "{\"squad\":[{\"id\":100,\"name\":\"Ollie Watkins\"}]}");   // the squad again: he stays
        assertThat(StatsJson.squadJson(tables, 58).orElseThrow()).contains("Morgan Rogers");
    }

    @Test
    void aScorerIsThePlayerWithHisGoalApiIdNeverOneWithTheSameName() {
        // two D. Ballards: Leyton Orient's scorer (id 2966970302) and Daniel Ballard (id 3073780095) in Chelsea's squad
        tables.saveSquad(61, "{\"squad\":[{\"id\":3073780095,\"name\":\"D. Ballard\",\"position\":\"Defenders\"}]}");
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":2966970302,\"name\":\"D. Ballard\"},\"team\":{\"id\":61},\"goals\":15}]}");
        assertThat(players.player(PlayerRepository.GOAL, "2966970302")).isNotEqualTo(players.player(PlayerRepository.GOAL, "3073780095"));
        assertThat(Db.query(store, "SELECT COUNT(*) FROM players", rs -> rs.getInt(1))).containsExactly(2);
        // the scorer table first, the squad after: the same player by the id
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":555,\"name\":\"N. Jackson\"},\"team\":{\"id\":58},\"goals\":5}]}");
        tables.saveSquad(58, "{\"squad\":[{\"id\":555,\"name\":\"Nicolas Jackson\"}]}");
        assertThat(players.player(PlayerRepository.GOAL, "555")).isEqualTo(players.player(PlayerRepository.GOAL_SCORER, "555"));
        assertThat(tables.scorersMissingFromSquads(List.of(58L))).isEmpty();
    }
}
