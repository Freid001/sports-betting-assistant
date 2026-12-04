package io.github.freid001.sportsbettingassistant.service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.model.SettingsApi;
import io.github.clockworkcastle.quartermaster.model.AppSetting;
import io.github.clockworkcastle.quartermaster.model.SettingsDefaults;
import io.github.clockworkcastle.quartermaster.model.Theme;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.service.ApiKeys;
import io.github.clockworkcastle.quartermaster.service.AppSettings;
import io.github.clockworkcastle.quartermaster.service.Settings;
import io.github.clockworkcastle.quartermaster.service.SetupState;
import io.github.freid001.sportsbettingassistant.config.BettingApis;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * The Sports Betting Assistant's settings, on the template's (io.github.clockworkcastle.quartermaster.settings): its two API keys,
 * what Refresh Odds fetches and the competitions switched off; and, declared (the template saves, draws and resets
 * them): the Stake Bar, Animations, Sounds, Data Refresh, the bet windows, Live Odds and Commentary. Their defaults can
 * be changed in application.yaml's settings.defaults. The theme, Reset Default Settings and whether the app is set
 * up are the template's.
 */
@Service
public class SettingsService {

    // ---------------------------------------------------------------- declared (the template saves, draws and resets them)

    public static final AppSetting STAKE_BAR = AppSetting.onOff("stake-bar", "Stake Bar", true,
            "Shows £ stake buttons in the top bar (on wide screens). Pick one to see what each bet would return.").order(10);
    public static final AppSetting ANIMATIONS = AppSetting.onOff("match-animations", "Animations", true,
            "The banners on a match page while it's being played: GOAL!, cards, penalties, kick-off, half time, full time "
            + "and the note when a bet window's odds come in.").order(20);
    public static final AppSetting SOUNDS = AppSetting.onOff("match-sounds", "Sounds", true,
            "The crowd, the referee's whistle and the bet window chime on a match page. Your browser plays them once "
            + "you've clicked on the page.").order(30);
    public static final AppSetting SHOW_API_COSTS = AppSetting.onOff("show-api-costs", "Show API Costs", false,
            "A small badge on each button that spends GOAL API calls or The Odds API's credits, with what it costs.").order(40);
    /** Data Refresh: how often followed games are refreshed while they're on, in minutes; 0: Off. In Live Data. */
    public static final AppSetting LIVE_REFRESH = AppSetting.choice("live-refresh", "Data Refresh", "2", null,
            "1", "1'", "2", "2'", "5", "5'", "10", "10'", "0", "Off").placed();
    /** Bet Windows: which points of a followed game fetch the in-play odds (Live Odds). In Live Data. */
    public static final AppSetting BET_WINDOWS = AppSetting.many("bet-windows", "Bet Windows", List.of("HT", "60", "80"), null,
            "30", "30'", "HT", "HT", "60", "60'", "80", "80'").placed();
    /** Live Odds: the bookmaker's in-play odds at each bet window of a followed game. In Live Data. */
    public static final AppSetting LIVE_ODDS = AppSetting.onOff("live-odds", "Live Odds", true, null).placed();
    /** Live Commentary: read at each Data Refresh (1 GOAL API call each time). In Live Data. */
    public static final AppSetting LIVE_COMMENTARY = AppSetting.onOff("live-commentary", "Live Commentary", true, null).placed();
    static final List<AppSetting> DECLARED = List.of(STAKE_BAR, ANIMATIONS, SOUNDS, SHOW_API_COSTS, LIVE_REFRESH, BET_WINDOWS, LIVE_ODDS, LIVE_COMMENTARY);

    /** The declared settings, as beans for the template. */
    @Configuration
    public static class Declared {
        @Bean AppSetting stakeBarSetting() { return STAKE_BAR; }
        @Bean AppSetting animationsSetting() { return ANIMATIONS; }
        @Bean AppSetting soundsSetting() { return SOUNDS; }
        @Bean AppSetting showApiCostsSetting() { return SHOW_API_COSTS; }
        @Bean AppSetting liveRefreshSetting() { return LIVE_REFRESH; }
        @Bean AppSetting betWindowsSetting() { return BET_WINDOWS; }
        @Bean AppSetting liveOddsSetting() { return LIVE_ODDS; }
        @Bean AppSetting liveCommentarySetting() { return LIVE_COMMENTARY; }
    }

    /** The rest's defaults, as the template's SettingsDefaults: Refresh Odds and the competitions. */
    @Component
    public static class BettingDefaults implements SettingsDefaults {
        @Override
        public Map<String, String> values() {
            return Map.of("odds", "on", "refresh-scope", "off", "refresh-match-result", "on");
        }

        @Override
        public Map<String, List<String>> lists() {
            return Map.of("refresh-markets", List.of(), "competitions-off", List.of());
        }
    }

    private final Settings settings;
    private final AppSettings app;
    private final ApiKeys keys;
    private final SetupState setup;

    @Autowired
    public SettingsService(Settings settings, AppSettings app, ApiKeys keys, SetupState setup) {
        this.settings = settings;
        this.app = app;
        this.keys = keys;
        this.setup = setup;
    }

    /**
     * For tests: the settings in this database, with the app's defaults ({@code env}: application.yaml's
     * settings.defaults, or null), its two API keys (not checked) and no storage step (set up = both keys saved).
     */
    public SettingsService(Store store, Environment env) {
        this.settings = new Settings(store, List.of(new BettingDefaults(), new AppSettings.Defaults(DECLARED)), env);
        this.app = new AppSettings(settings, DECLARED);
        this.keys = new ApiKeys(settings, List.of(BettingApis.described("odds-api"), BettingApis.described("goal-api")));
        this.setup = null;
    }

    /** For tests: the settings in this database, with the built-in defaults. */
    public static SettingsService on(Store store) {
        return new SettingsService(store, null);
    }

    /** The declared settings (AppSetting): read or set any by key. */
    public AppSettings app() {
        return app;
    }

    /** The template's settings (the theme, any setting by name). */
    public Settings settings() {
        return settings;
    }

    // ---------------------------------------------------------------- API keys (the template's ApiKeys)

    /** The key saved for an API ("odds-api", "goal-api"), or "" if none. */
    public String apiKey(String name) {
        return keys.key(name);
    }

    /** Set up: a storage location chosen and both keys saved (the template's SetupState). */
    public boolean ready() {
        return setup != null ? setup.ready() : keys.allSet();
    }

    /** Both API keys saved. */
    public boolean keysSet() {
        return keys.allSet();
    }

    /** Saves a key (blank removes it). */
    public void setApiKey(String name, String value) {
        keys.set(name, value);
    }

    public SettingsApi.KeyStatus keyStatus(String name) {
        return keys.status(name);
    }

    // ---------------------------------------------------------------- the template's

    public Theme theme() {
        return settings.theme();
    }

    public void setTheme(String key) {
        settings.setTheme(key);
    }

    public Map<String, Object> defaults() {
        return settings.defaults();
    }

    public void saveDefaultsIfNew() {
        settings.saveDefaultsIfNew();
    }

    public void resetToDefaults() {
        settings.resetToDefaults();
    }

    public void reread() {
        settings.reread();
    }

    // ---------------------------------------------------------------- Refresh Odds

    /**
     * Extra Markets: "off", or "favs" (On: favourite teams' matches on Refresh Odds, and games watched live at their
     * bet windows). "all" (every match), from before, is read and saved as "favs".
     */
    public static final List<String> SCOPES = List.of("off", "favs", "all");
    private static final Pattern MARKET = Pattern.compile("[a-z0-9_]{1,60}");

    /**
     * What Refresh Odds fetches (the bookmaker is a setting of its own, shared with live odds):
     * {saved, matchResult, scope, markets}. saved is false until they're first saved.
     */
    public RefreshOptions refreshOptions() {
        return new RefreshOptions(saved("refresh-scope").isPresent(),
                true,   // always: the match odds everything else builds on (Bookmaker Off fetches none)
                saved("refresh-scope").filter(SCOPES::contains).map(x -> "all".equals(x) ? "favs" : x)
                        .orElse(defaultOf("refresh-scope")),
                values("refresh-markets"));
    }

    /** What Refresh Odds fetches. saved: false until they're first saved; scope: off or favs. */
    public record RefreshOptions(@Schema(description = "Saved at least once") boolean saved,
                                 @Schema(example = "true") boolean matchResult,
                                 @Schema(description = "off or favs", example = "favs") String scope,
                                 @Schema(example = "[\"btts\"]") List<String> markets) {
        public RefreshOptions {
            markets = markets == null ? List.of() : List.copyOf(markets);
        }
    }

    public void setRefreshOptions(boolean matchResult, String scope, List<String> markets) {
        if (!SCOPES.contains(scope)) {
            throw new IllegalArgumentException("Unknown scope: " + scope);
        }
        for (String m : markets) {
            if (!MARKET.matcher(m).matches()) {
                throw new IllegalArgumentException("Bad market: " + m);
            }
        }
        settings.transaction(() -> {
            saveOn("refresh-match-result", true);   // (can't be turned off: Bookmaker Off is the way to fetch nothing)
            save("refresh-scope", "all".equals(scope) ? "favs" : scope);
            saveValues("refresh-markets", markets);
        });
    }

    // ---------------------------------------------------------------- the declared ones, read (and set, for tests)

    /** Data Refresh, in minutes (0: Off). */
    public int liveRefreshMinutes() {
        return Integer.parseInt(app.choice(LIVE_REFRESH.key()));
    }

    public void setLiveRefreshMinutes(int minutes) {
        app.set(LIVE_REFRESH.key(), String.valueOf(minutes));
    }

    public boolean liveCommentary() {
        return app.isOn(LIVE_COMMENTARY.key());
    }

    public void setLiveCommentary(boolean on) {
        app.set(LIVE_COMMENTARY.key(), String.valueOf(on));
    }

    public boolean liveOdds() {
        return app.isOn(LIVE_ODDS.key());
    }

    public void setLiveOdds(boolean on) {
        app.set(LIVE_ODDS.key(), String.valueOf(on));
    }

    /** The bet windows picked, in match order (30, HT, 60, 80). */
    public List<String> betWindows() {
        return app.many(BET_WINDOWS.key());
    }

    public void setBetWindows(List<String> windows) {
        app.set(BET_WINDOWS.key(), String.join(",", windows));
    }

    public boolean stakeBar() {
        return app.isOn(STAKE_BAR.key());
    }

    /** Show API Costs: badges on the buttons that spend calls (off unless switched on). */
    public boolean showApiCosts() {
        return app.isOn(SHOW_API_COSTS.key());
    }

    public boolean animations() {
        return app.isOn(ANIMATIONS.key());
    }

    public boolean sounds() {
        return app.isOn(SOUNDS.key());
    }

    // ---------------------------------------------------------------- Odds (the Bookmaker's Off)

    /** Odds: on unless the Bookmaker is set to Off in Settings; off, no Odds API credits are spent at all. */
    public boolean oddsOn() {
        return isOn("odds");
    }

    public void setOddsOn(boolean on) {
        saveOn("odds", on);
    }

    /**
     * Competitions: the configured ones (football.tournaments, as API sport keys) switched off in Settings. Saved as
     * the ones off, so a newly configured competition starts on.
     */
    public List<String> competitionsOff() {
        return values("competitions-off");
    }

    public void setCompetitionsOff(List<String> off) {
        saveValues("competitions-off", off);
    }

    private void save(String name, String value) {
        settings.save(name, value);
    }

    private Optional<String> saved(String name) {
        return settings.saved(name);
    }

    private List<String> values(String setting) {
        return settings.values(setting);
    }

    private void saveValues(String setting, List<String> values) {
        settings.saveValues(setting, values);
    }

    private boolean isOn(String name) {
        return settings.isOn(name);
    }

    private void saveOn(String name, boolean on) {
        settings.setOn(name, on);
    }

    /** A setting's default (BettingDefaults, or application.yaml's). */
    private String defaultOf(String name) {
        return settings.defaultOf(name);
    }
}
