package io.github.freid001.sportsbettingassistant.controller;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.web.ErrorResponseException;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.service.LiveService;
import io.github.freid001.sportsbettingassistant.service.LiveServiceTest;
import io.github.freid001.sportsbettingassistant.support.TempStore;

class LiveStatsControllerTest {

    @TempDir
    Path tmp;

    @Test
    void popUpLoadsGamesThenSavesTicks() {
        LiveServiceTest.FakeApi api = new LiveServiceTest.FakeApi();
        Store store = TempStore.in(tmp);
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", "g1");
        f.put("leagueId", "L1");
        f.put("kickoffUtc", Instant.now().plusSeconds(7200).toString());
        f.put("matchStatus", "SCHEDULED");
        f.put("matchLive", "0");
        api.answers.put("/leagues/L1/fixtures", Map.of("data", List.of(f)));
        Steward steward = Steward.forTests(new GoalApiAllowance());
        GoalRefresh.Live wiring = GoalRefresh.live(steward, api, store);
        LiveService service = new LiveService(api, wiring.goal(), wiring.endpoints(), steward, new MockEnvironment().withProperty("goal-api.leagues.epl", "L1"),
                store, 5, 20, 50);
        wiring.service().set(service);
        LiveStatsController c = new LiveStatsController(service, null);

        assertThat(json(c.state())).startsWith("{\"data\":{").contains("\"configured\":true").contains("\"fixtures\":[]");
        assertThat(json(c.fixtures(false))).contains("\"id\":\"g1\"");
        assertThat(json(c.track(new LiveStatsController.Track(List.of("g1", "unknown"))))).contains("\"tracked\":[\"g1\"]");
        assertThat(json(c.match("g1"))).contains("\"tracked\":true").contains("\"stats\":null");
        assertThat(json(c.track(new LiveStatsController.Track(null)))).contains("\"tracked\":[]");
        // a game we don't know: a 404 Problem Detail saying why
        assertThatThrownBy(() -> c.follow("no-such-game", true)).isInstanceOf(ErrorResponseException.class)
                .satisfies(e -> assertThat(((ErrorResponseException) e).getStatusCode().value()).isEqualTo(404));
        store.close();
    }
}
