package com.sportsbettingassistant.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sportsbettingassistant.football.live.GoalApiClient;
import com.sportsbettingassistant.store.Store;
import com.sportsbettingassistant.support.TempStore;

/** Saving an API key: it's tried first, and only kept if it works. */
class SettingsControllerTest {

    @TempDir
    Path tmp;
    Store store;
    SettingsService settings;
    SettingsController controller;
    int goalCalls;

    @BeforeEach
    void setUp() {
        store = TempStore.in(tmp);
        settings = new SettingsService(store, tmp.resolve("no-such.env"));
        GoalApiClient goal = new GoalApiClient("", "http://localhost") {
            @Override
            public Map<String, Object> getJson(String path, Map<String, String> params) {
                goalCalls++;
                if (!"good-key".equals(settings.apiKey("goal-api"))) {
                    throw new IllegalStateException("GOAL API 401: invalid key");
                }
                return Map.of("data", java.util.List.of());
            }
        };
        controller = new SettingsController(settings, null, goal);
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void aNewInstallGetsSetupAndOnceSetUpItsSettings() {
        assertThat(controller.page()).isEqualTo("redirect:/setup");    // no keys yet
        assertThat(controller.setup()).isEqualTo("setup");
        settings.setApiKey("goal-api", "pasted-key-abcd");
        settings.setApiKey("odds-api", "pasted-key-efgh");
        assertThat(controller.page()).isEqualTo("settings");
        assertThat(controller.setup()).isEqualTo("redirect:/settings");
    }

    @Test
    void resetPutsTheDefaultsBackAndKeepsTheKey() {
        controller.saveKey("goal-api", "{\"key\":\"good-key\"}");
        settings.setLiveRefreshMinutes(10);
        settings.setTheme("blue");
        settings.setRefreshOptions(true, "favs", java.util.List.of("btts"));
        var res = controller.reset();
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(settings.apiKey("goal-api")).isEqualTo("good-key");
        assertThat(settings.liveRefreshMinutes()).isEqualTo(2);
        assertThat(settings.theme().key()).isEqualTo("black");
        assertThat(settings.refreshOptions()).containsEntry("scope", "off").containsEntry("markets", java.util.List.of());
    }

    @Test
    void competitionsSwitchedOffAreSavedAndCanAllBeSwitchedOnAgain() {
        controller.competitions("soccer_epl,soccer_fifa_world_cup");
        assertThat(settings.competitionsOff()).containsExactly("soccer_epl", "soccer_fifa_world_cup");
        controller.competitions("");
        assertThat(settings.competitionsOff()).isEmpty();
    }

    @Test
    void aKeyThatWorksIsSaved() {
        var res = controller.saveKey("goal-api", "{\"key\":\"good-key\"}");
        assertThat(res.getStatusCode().value()).isEqualTo(200);
        assertThat(settings.apiKey("goal-api")).isEqualTo("good-key");
        assertThat(goalCalls).isEqualTo(1);   // tried once
    }

    @Test
    void aKeyThatDoesntWorkIsNotSavedAndTheOldOneStays() {
        controller.saveKey("goal-api", "{\"key\":\"good-key\"}");
        var res = controller.saveKey("goal-api", "{\"key\":\"wrong-key\"}");
        assertThat(res.getStatusCode().value()).isEqualTo(422);
        assertThat(res.getBody()).contains("didn't work, so it wasn't saved").contains("invalid key");
        assertThat(settings.apiKey("goal-api")).isEqualTo("good-key");
    }

    @Test
    void anEmptyKeyRemovesItWithoutTryingIt() {
        controller.saveKey("goal-api", "{\"key\":\"good-key\"}");
        int before = goalCalls;
        controller.saveKey("goal-api", "{\"key\":\"\"}");
        assertThat(settings.apiKey("goal-api")).isEmpty();
        assertThat(goalCalls).isEqualTo(before);
    }
}
