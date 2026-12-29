package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.clockworkcastle.steward.Steward;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.support.JsonOf;

class TeamLogoServiceTest {

    private static final String PL_TEAMS = "{\"data\":[{\"id\":\"g3081\",\"apiId\":\"3081\",\"name\":\"Arsenal\","
            + "\"badge\":\"https://b/3081_arsenal.jpg\",\"country\":\"England\",\"venueName\":\"Emirates Stadium\"}]}";
    private static final String PL = "/leagues/" + Competitions.GOAL_LEAGUES.get("PL") + "/teams";

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    FootballRepository tables;

    @BeforeEach
    void start() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    GoalRefresh.Live wiring;

    /** As the app has it: the teams call through Steward's endpoints. */
    private TeamLogoService logos(String key) {
        Steward steward = Steward.forTests(new GoalApiAllowance());
        GoalApiClient client = new GoalApiClient(key, api.url(), steward);
        wiring = GoalRefresh.live(steward, client, store);
        return new TeamLogoService(wiring.goal(), client, tables);
    }

    @Test
    void badgesAreFetchedOnceThenReadFromTheTables() {
        api.answer(PL, 200, PL_TEAMS);
        TeamLogoService logos = logos("k");

        String json = json(logos.teams("epl", false).orElseThrow());
        assertThat(json).contains("\"name\":\"Arsenal\"").contains("\"shortName\":\"Arsenal\"")
                .contains("\"crest\":\"https://b/3081_arsenal.jpg\"").contains("\"area\":{\"name\":\"England\"}")
                .doesNotContain("Emirates");   // only what the pages use is kept
        assertThat(logos.teams("epl", false).map(JsonOf::json)).contains(json);
        assertThat(api.count(PL)).isEqualTo(1);
        assertThat(wiring.endpoints().call(GoalEndpoints::teams, "PL").due().age()).as("in Steward's fetch log").isNotNull();

        logos.teams("epl", true);   // refresh asks again
        assertThat(api.count(PL)).isEqualTo(2);
        assertThat(api.last().header("Authorization")).isEqualTo("Bearer k");
    }

    @Test
    void tournamentsWithoutACompetitionUseEveryTeamSaved() {
        TeamLogoService logos = logos("k");
        assertThat(logos.teams("some_other_cup", false)).isEmpty();   // nothing saved yet
        api.answer(PL, 200, PL_TEAMS);
        logos.teams("epl", false);
        assertThat(json(logos.teams("some_other_cup", false).orElseThrow())).contains("\"name\":\"Arsenal\"").contains("\"all\":true");
        assertThat(api.count(PL)).isEqualTo(1);
    }

    @Test
    void withoutAKeyOnlyWhatIsSavedIsUsed() {
        TeamLogoService logos = logos("");
        assertThat(logos.hasKey()).isFalse();
        assertThat(logos.teams("uefa_champs_league", false)).isEmpty();
        tables.saveTeams("CL", "{\"teams\":[]}");
        assertThat(logos.teams("uefa_champs_league", true).map(JsonOf::json)).contains("{\"teams\":[]}");
        assertThat(api.requests).isEmpty();
    }

    @Test
    void aFailedCallIsTriedOnceADayNotOnEveryPageLoad() {
        api.answer(PL, 500, "{\"message\":\"down\"}");
        TeamLogoService logos = logos("k");
        assertThat(logos.teams("epl", false)).isEmpty();
        assertThat(logos.teams("epl", false)).isEmpty();
        assertThat(api.count(PL)).isEqualTo(1);
    }
}
