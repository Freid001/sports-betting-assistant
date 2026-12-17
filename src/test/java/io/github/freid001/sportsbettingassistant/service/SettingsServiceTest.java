package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.config.BettingApis;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.support.Db;

class SettingsServiceTest {

    @TempDir
    Path tmp;
    Store store;
    SettingsService settings;

    @BeforeEach
    void setUp() {
        store = TempStore.in(tmp);
        settings = SettingsService.on(store);
    }

    @AfterEach
    void stop() {
        store.close();
    }

    @Test
    void keysAreSavedShownOnlyInPartAndRemoved() {
        assertThat(settings.apiKey("odds-api")).isEmpty();
        assertThat(settings.keyStatus("odds-api").set()).isFalse();

        settings.setApiKey("odds-api", "  pasted-key-abcd  ");
        assertThat(settings.apiKey("odds-api")).isEqualTo("pasted-key-abcd");
        var st = settings.keyStatus("odds-api");
        assertThat(st.set()).isTrue();
        assertThat(st.ending()).isEqualTo("abcd");
        assertThat(st.key()).isEqualTo("pasted-key-abcd");   // for the Settings page's masked box
        assertThat(st.getKey()).isEqualTo("https://dash.the-odds-api.com/api-subscriptions");

        settings.setApiKey("odds-api", "");
        assertThat(settings.apiKey("odds-api")).isEmpty();
    }

    @Test
    void readyWithTheGoalKeyAloneTheOddsKeyIsOptional() {
        assertThat(settings.ready()).isFalse();
        settings.setApiKey("odds-api", "odds-key-1234");
        assertThat(settings.ready()).as("odds only: GOAL is required").isFalse();
        settings.setApiKey("odds-api", "");
        settings.setApiKey("goal-api", "goal-key-5678");
        assertThat(settings.ready()).as("GOAL only").isTrue();
        assertThat(settings.oddsKey()).isFalse();
        settings.setApiKey("odds-api", "odds-key-1234");
        assertThat(settings.oddsKey()).isTrue();
        assertThat(BettingApis.described("odds-api").required()).isFalse();
        assertThat(BettingApis.described("goal-api").required()).isTrue();
    }

    @Test
    void oddTextAndUnknownApisAreRefused() {
        assertThatThrownBy(() -> settings.setApiKey("goal-api", "has spaces in it")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings.setApiKey("goal-api", "short")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings.setApiKey("other", "abcdefghijk")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void theThemeIsBlackUntilAnotherIsPicked() {
        assertThat(settings.theme().key()).isEqualTo("black");
        settings.setTheme("yellow");
        assertThat(settings.theme().color()).as("toned down: easier on the eyes").isEqualTo("#c9a227");
        assertThat(settings.theme().text()).isEqualTo("#212529");   // dark text on a light colour
        assertThat(settings.theme().toMap()).containsEntry("ink", "#7a5c00");
        assertThat(SettingsService.on(store).theme().key()).isEqualTo("yellow");   // kept
        assertThatThrownBy(() -> settings.setTheme("rainbow")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void refreshOddsChoicesAreKept() {
        assertThat(settings.refreshOptions()).isEqualTo(new SettingsService.RefreshOptions(true, true, "off", List.of()));
        settings.setRefreshOptions(false, "favs", List.of("btts", "alternate_totals"));
        assertThat(SettingsService.on(store).refreshOptions()).as("Home / Draw / Away can't be turned off")
                .isEqualTo(new SettingsService.RefreshOptions(true, true, "favs", List.of("btts", "alternate_totals")));
        assertThatThrownBy(() -> settings.setRefreshOptions(true, "some", List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> settings.setRefreshOptions(true, "all", List.of("x;y"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void liveRefreshIsTwoMinutesUntilAnotherIsPicked() {
        assertThat(settings.liveRefreshMinutes()).as("the default: Medium usage").isEqualTo(2);
        settings.setLiveRefreshMinutes(5);
        assertThat(SettingsService.on(store).liveRefreshMinutes()).isEqualTo(5);
        assertThatThrownBy(() -> settings.setLiveRefreshMinutes(3)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void oddsAreOnUntilTheBookmakerIsSetToOff() {
        assertThat(settings.oddsOn()).isTrue();
        settings.setOddsOn(false);
        assertThat(SettingsService.on(store).oddsOn()).isFalse();
    }

    @Test
    void liveCommentaryIsOnUntilSwitchedOff() {
        assertThat(settings.liveCommentary()).isTrue();
        settings.setLiveCommentary(false);
        assertThat(SettingsService.on(store).liveCommentary()).isFalse();
        settings.setLiveCommentary(true);
        assertThat(settings.liveCommentary()).isTrue();
    }

    @Test
    void resetSettingsPutsEverySettingBackButKeepsTheKeys() {
        settings.setApiKey("odds-api", "pasted-key-abcd");
        settings.setLiveRefreshMinutes(10);
        settings.setBetWindows(List.of("30"));
        settings.setLiveOdds(false);
        settings.setLiveCommentary(false);
        settings.setCompetitionsOff(List.of("soccer_epl"));
        settings.setRefreshOptions(true, "favs", List.of("btts"));
        settings.setOddsOn(false);
        settings.setTheme("blue");
        settings.app().set("stake-bar", "false");
        settings.app().set("match-animations", "false");
        settings.app().set("match-sounds", "false");
        assertThat(settings.theme().key()).isEqualTo("blue");
        settings.resetToDefaults();
        assertThat(settings.theme().key()).as("Black again, straight away").isEqualTo("black");
        assertThat(settings.stakeBar()).isTrue();
        assertThat(settings.animations()).isTrue();
        assertThat(settings.sounds()).isTrue();
        assertThat(settings.apiKey("odds-api")).as("the key is kept").isEqualTo("pasted-key-abcd");
        assertThat(settings.liveRefreshMinutes()).isEqualTo(2);
        assertThat(settings.betWindows()).containsExactly("HT", "60", "80");
        assertThat(settings.liveOdds()).isTrue();
        assertThat(settings.liveCommentary()).isTrue();
        assertThat(settings.competitionsOff()).isEmpty();
        assertThat(settings.refreshOptions().scope()).isEqualTo("off");
        assertThat(settings.refreshOptions().markets()).isEmpty();
        assertThat(settings.oddsOn()).isTrue();
    }

    @Test
    void resetSavesTheConfiguredDefaultsIntoTheDatabase() {
        var env = new MockEnvironment()
                .withProperty("settings.defaults.live-refresh", "5").withProperty("settings.defaults.theme", "blue")
                .withProperty("settings.defaults.bet-windows[0]", "80").withProperty("settings.defaults.live-odds", "false");
        settings.setApiKey("goal-api", "pasted-key-abcd");
        settings = new SettingsService(store, env);   // (the next start, with these defaults in application.yaml)
        settings.setLiveRefreshMinutes(10);
        settings.resetToDefaults();
        assertThat(settings.liveRefreshMinutes()).isEqualTo(5);
        assertThat(settings.theme().key()).isEqualTo("blue");
        assertThat(settings.betWindows()).containsExactly("80");
        assertThat(settings.liveOdds()).as("YAML's off").isFalse();
        // saved in the database, not just fallbacks
        assertThat(Db.first(store, "SELECT value FROM settings WHERE name = 'live-refresh'", rs -> rs.getString(1))).contains("5");
        assertThat(Db.first(store, "SELECT value FROM settings WHERE name = 'theme'", rs -> rs.getString(1))).contains("blue");
        assertThat(settings.apiKey("goal-api")).isEqualTo("pasted-key-abcd");
    }

    @Test
    void aNewDatabaseGetsTheDefaultsSavedIn() {
        assertThat(Db.first(store, "SELECT value FROM settings WHERE name = 'live-refresh'", rs -> rs.getString(1))).contains("2");
        assertThat(Db.first(store, "SELECT COUNT(*) FROM setting_values WHERE setting = 'bet-windows'", rs -> rs.getInt(1))).contains(3);
        // one with settings already: left as it is
        settings.setLiveRefreshMinutes(10);
        settings = new SettingsService(store, new MockEnvironment().withProperty("settings.defaults.live-refresh", "1"));
        assertThat(settings.liveRefreshMinutes()).isEqualTo(10);
    }

    @Test
    void theDefaultsAreMediumUsageTwoMinutesHtSixtyEightyLiveOddsAndCommentaryOn() {
        assertThat(settings.liveRefreshMinutes()).isEqualTo(2);
        assertThat(settings.betWindows()).containsExactly("HT", "60", "80");
        assertThat(settings.liveOdds()).isTrue();
        assertThat(settings.liveCommentary()).isTrue();
    }

    @Test
    void betWindowsAreHtSixtyAndEightyUntilPickedAndCanBeAnyOrNone() {
        assertThat(settings.betWindows()).as("the default: Medium usage").containsExactly("HT", "60", "80");
        settings.setBetWindows(List.of("80", "HT"));
        assertThat(settings.betWindows()).containsExactly("HT", "80");   // in match order
        settings.setBetWindows(List.of());
        assertThat(settings.betWindows()).isEmpty();
        assertThatThrownBy(() -> settings.setBetWindows(List.of("25"))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void liveOddsAreOnUntilSwitchedOff() {
        assertThat(settings.liveOdds()).isTrue();
        settings.setLiveOdds(false);
        assertThat(SettingsService.on(store).liveOdds()).isFalse();
    }

    @Test
    void theStakeBarIsOnUntilSwitchedOff() {
        assertThat(settings.stakeBar()).isTrue();
        settings.app().set("stake-bar", "false");
        assertThat(SettingsService.on(store).stakeBar()).isFalse();
        settings.app().set("stake-bar", "true");
        assertThat(settings.stakeBar()).isTrue();
    }

    @Test
    void matchAnimationsAndSoundsAreOnUntilSwitchedOffEachOnItsOwn() {
        assertThat(settings.animations()).isTrue();
        assertThat(settings.sounds()).isTrue();
        settings.app().set("match-sounds", "false");
        assertThat(SettingsService.on(store).sounds()).isFalse();
        assertThat(settings.animations()).isTrue();
        settings.app().set("match-animations", "false");
        settings.app().set("match-sounds", "true");
        assertThat(settings.animations()).isFalse();
        assertThat(settings.sounds()).isTrue();
    }

    @Test
    void clientsUseANewKeyWithoutARestart() {
        try (FakeServer api = new FakeServer()) {
            api.answer("/leagues", 200, "{\"data\":[]}");
            GoalApiClient goal = new GoalApiClient("", api.url());   // no key of its own: the Settings page's
            goal.setSettings(settings);
            assertThat(goal.configured()).isFalse();
            settings.setApiKey("goal-api", "goal-key-5678");
            assertThat(goal.configured()).isTrue();
            goal.getJson("/leagues", Map.of());
            assertThat(api.last().header("Authorization")).isEqualTo("Bearer goal-key-5678");
        }
    }

}
