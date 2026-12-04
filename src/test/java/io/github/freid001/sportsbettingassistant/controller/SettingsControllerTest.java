package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.support.TempStore;

import io.github.clockworkcastle.quartermaster.model.ApiKey;
import io.github.clockworkcastle.quartermaster.service.ApiKeys;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.BettingApis;
import io.github.freid001.sportsbettingassistant.service.SettingsService;

/** The app's own settings endpoints, and its two API keys as the template's ApiKey beans. */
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
        settings = SettingsService.on(store);
        controller = new SettingsController(settings);
    }

    @AfterEach
    void close() {
        store.close();
    }

    @Test
    void competitionsSwitchedOffAreSavedAndCanAllBeSwitchedOnAgain() {
        controller.competitions("soccer_epl,soccer_fifa_world_cup");
        assertThat(settings.competitionsOff()).containsExactly("soccer_epl", "soccer_fifa_world_cup");
        assertThat(controller.competitions("").data().off()).isEmpty();
        assertThat(settings.competitionsOff()).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void theAppsSettingsAreSavedAndGoInTheSettingsPagesAnswer() {
        // the declared ones: through the template's AppSettings (POST /api/settings/app/{key})
        settings.app().change("stake-bar", "off");
        settings.app().change("match-animations", "off");
        settings.app().change("match-sounds", "on");
        settings.app().change("live-refresh", "5");
        settings.app().change("live-commentary", "off");
        settings.app().change("live-odds", "off");
        settings.app().change("bet-windows", "HT,30");
        assertThat(controller.odds(false).data().odds()).isFalse();
        assertThat(controller.refresh(new SettingsController.NewRefreshOptions(true, "favs", List.of("btts"))).data().markets())
                .containsExactly("btts");
        assertThat(settings.stakeBar()).isFalse();
        assertThat(settings.animations()).isFalse();
        assertThat(settings.sounds()).isTrue();
        assertThat(settings.liveRefreshMinutes()).isEqualTo(5);
        assertThat(settings.liveCommentary()).isFalse();
        assertThat(settings.liveOdds()).isFalse();
        assertThat(settings.betWindows()).containsExactly("30", "HT");
        Map<String, Object> out = new LinkedHashMap<>();
        new SettingsController.BettingValues(settings).addTo(out);
        assertThat(out).containsEntry("odds", false);
        assertThat(out.get("refresh")).isEqualTo(new SettingsService.RefreshOptions(true, true, "favs", List.of("btts")));
        settings.app().addTo(out);
        assertThat((List<Map<String, Object>>) out.get("appSettings")).extracting(m -> m.get("key"))
                .containsExactly("stake-bar", "match-animations", "match-sounds", "show-api-costs", "live-refresh", "bet-windows", "live-odds", "live-commentary");
    }

    @Test
    void resetPutsTheAppsDefaultsBackAndKeepsTheKeys() {
        settings.setApiKey("goal-api", "pasted-key-abcd");
        settings.setLiveRefreshMinutes(10);
        settings.setRefreshOptions(true, "favs", List.of("btts"));
        settings.setBetWindows(List.of());
        settings.resetToDefaults();
        assertThat(settings.apiKey("goal-api")).isEqualTo("pasted-key-abcd");
        assertThat(settings.liveRefreshMinutes()).isEqualTo(2);
        assertThat(settings.betWindows()).containsExactly("HT", "60", "80");
        assertThat(settings.refreshOptions().scope()).isEqualTo("off");
        assertThat(settings.refreshOptions().markets()).isEmpty();
    }

    @Test
    void goalApisKeyIsTriedWithOneCallAndOnlyKeptIfItWorks() {
        GoalApiClient goal = new GoalApiClient("", "http://localhost") {
            @Override
            public Map<String, Object> getJson(String path, Map<String, String> params) {
                goalCalls++;
                if (!"good-key-1234".equals(settings.apiKey("goal-api"))) {
                    throw new IllegalStateException("GOAL API 401: invalid key");
                }
                return Map.of("data", List.of());
            }
        };
        StaticListableBeanFactory beans = new StaticListableBeanFactory();
        beans.addBean("goal", goal);
        ApiKey key = new BettingApis.GoalApiKey(beans.getBeanProvider(GoalApiClient.class));
        ApiKeys keys = new ApiKeys(settings.settings(), List.of(key));
        assertThat(keys.saveChecked("goal-api", "good-key-1234").ok()).isTrue();
        assertThat(goalCalls).isEqualTo(1);   // tried once
        ApiKey.Check bad = keys.saveChecked("goal-api", "wrong-key-999");
        assertThat(bad.ok()).isFalse();
        assertThat(bad.message()).contains("invalid key");
        assertThat(settings.apiKey("goal-api")).as("the old one stays").isEqualTo("good-key-1234");
    }

    @Test
    void bothApisSayWhatTheyreForAndWhereToGetAKey() {
        ApiKey odds = BettingApis.described("odds-api"), goal = BettingApis.described("goal-api");
        assertThat(odds.label()).isEqualTo("The Odds API");
        assertThat(odds.uses()).contains("Bookmaker odds for every match");
        assertThat(odds.plansUrl()).isEqualTo("https://the-odds-api.com/#get-access");
        assertThat(odds.checkCost()).contains("free");
        assertThat(goal.label()).isEqualTo("GOAL API");
        assertThat(goal.plans()).contains("Free: 1,000 calls a day");
        assertThat(goal.getKeyUrl()).isEqualTo("https://goal-api.com/dashboard/api-keys");
        assertThat(goal.checkCost()).isEqualTo("1 GOAL API call");
    }
}
