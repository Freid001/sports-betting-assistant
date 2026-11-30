package io.github.freid001.sportsbettingassistant.settings;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import io.github.freid001.localapp.settings.ApiKey;
import io.github.freid001.localapp.settings.ApiKeys;
import io.github.freid001.localapp.settings.Settings;
import io.github.freid001.localapp.settings.SettingsDefaults;
import io.github.freid001.localapp.settings.SetupState;
import io.github.freid001.localapp.settings.Theme;
import io.github.freid001.localapp.store.Store;

/**
 * The Sports Betting Assistant's settings, on the template's (io.github.freid001.localapp.settings): its two API keys,
 * what Refresh Odds fetches, Data Refresh, the bet windows, Live Odds and Commentary, the competitions switched off,
 * the Stake Bar, Animations and Sounds. Saved in the template's settings tables; their defaults are BettingDefaults
 * (application.yaml's settings.defaults can change them). The theme, Reset Default Settings and whether the app is set
 * up are the template's.
 */
@Service
public class SettingsService {

    /** The defaults (Medium usage; the user makes it higher or lower), as the template's SettingsDefaults. */
    @org.springframework.stereotype.Component
    public static class BettingDefaults implements SettingsDefaults {
        @Override
        public Map<String, String> values() {
            Map<String, String> d = new LinkedHashMap<>();
            d.put("live-refresh", "2");
            d.put("live-odds", "on");
            d.put("live-commentary", "on");
            d.put("odds", "on");
            d.put("refresh-scope", "off");
            d.put("refresh-match-result", "on");
            d.put("stake-bar", "on");
            d.put("match-animations", "on");
            d.put("match-sounds", "on");
            return d;
        }

        @Override
        public Map<String, List<String>> lists() {
            return Map.of("bet-windows", DEFAULT_BET_WINDOWS, "refresh-markets", List.of(), "competitions-off", List.of());
        }

        /** The bet windows count as picked once saved (none picked is a choice too). */
        @Override
        public void afterSaved(Settings settings) {
            settings.save("bet-windows-picked", "on");
        }
    }

    private final Settings settings;
    private final ApiKeys keys;
    private final SetupState setup;

    @Autowired
    public SettingsService(Settings settings, ApiKeys keys, SetupState setup) {
        this.settings = settings;
        this.keys = keys;
        this.setup = setup;
    }

    /**
     * For tests: the settings in this database, with the app's defaults ({@code env}: application.yaml's
     * settings.defaults, or null), its two API keys (not checked) and no storage step (set up = both keys saved).
     */
    public SettingsService(Store store, Environment env) {
        this.settings = new Settings(store, List.of(new BettingDefaults()), env);
        this.keys = new ApiKeys(settings, List.of(BettingApis.described("odds-api"), BettingApis.described("goal-api")));
        this.setup = null;
    }

    /** For tests: the settings in this database, with the built-in defaults. */
    public static SettingsService on(Store store) {
        return new SettingsService(store, null);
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

    public Map<String, Object> keyStatus(String name) {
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
    public Map<String, Object> refreshOptions() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("saved", saved("refresh-scope").isPresent());
        out.put("matchResult", true);   // always: the match odds everything else builds on (Bookmaker Off fetches none)
        out.put("scope", saved("refresh-scope").filter(SCOPES::contains).map(x -> "all".equals(x) ? "favs" : x)
                .orElse(defaultOf("refresh-scope")));
        out.put("markets", values("refresh-markets"));
        return out;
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

    // ---------------------------------------------------------------- Data Refresh

    /** How often followed games are refreshed while they're on, in minutes; 0: Off (not refreshed at all). */
    public static final List<Integer> LIVE_REFRESH = List.of(1, 2, 5, 10, 0);

    /** The app's defaults (Medium usage; the user makes it higher or lower): every 2 minutes, bet windows HT, 60, 80. */
    public static final int DEFAULT_LIVE_REFRESH = 2;
    public static final List<String> DEFAULT_BET_WINDOWS = List.of("HT", "60", "80");

    public int liveRefreshMinutes() {
        try {
            int m = Integer.parseInt(saved("live-refresh").orElse(defaultOf("live-refresh")));
            return LIVE_REFRESH.contains(m) ? m : DEFAULT_LIVE_REFRESH;
        } catch (NumberFormatException e) {
            return DEFAULT_LIVE_REFRESH;
        }
    }

    public void setLiveRefreshMinutes(int minutes) {
        if (!LIVE_REFRESH.contains(minutes)) {
            throw new IllegalArgumentException("Data Refresh is 1, 2, 5 or 10 minutes, or 0 for Off");
        }
        save("live-refresh", String.valueOf(minutes));
    }

    // ---------------------------------------------------------------- Live Commentary

    /**
     * Live Commentary: a followed live game's commentary is read at each Data Refresh (1 GOAL API call
     * each time); on unless switched off.
     */
    public boolean liveCommentary() {
        String v = saved("live-commentary").orElse(defaultOf("live-commentary"));
        return !("off".equals(v) || "0".equals(v));
    }

    public void setLiveCommentary(boolean on) {
        saveOn("live-commentary", on);
    }

    // ---------------------------------------------------------------- Odds (the Bookmaker's Off)

    /** Odds: on unless the Bookmaker is set to Off in Settings; off, no Odds API credits are spent at all. */
    public boolean oddsOn() {
        return isOn("odds");
    }

    public void setOddsOn(boolean on) {
        saveOn("odds", on);
    }

    /** Live Odds: the bookmaker's in-play odds at each timeline point of a followed game (on unless off). */
    public boolean liveOdds() {
        return isOn("live-odds");
    }

    public void setLiveOdds(boolean on) {
        saveOn("live-odds", on);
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

    /** The bet windows there are, in match order. */
    public static final List<String> BET_WINDOWS = List.of("30", "HT", "60", "80");

    /** Bet Windows: which of them fetch the in-play odds (Live Odds); HT, 60 and 80 until picked. */
    public List<String> betWindows() {
        if (saved("bet-windows-picked").isEmpty()) {
            List<String> d = settings.defaultListOf("bet-windows");
            return BET_WINDOWS.stream().filter(d::contains).toList();
        }
        List<String> picked = values("bet-windows");
        return BET_WINDOWS.stream().filter(picked::contains).toList();
    }

    public void setBetWindows(List<String> windows) {
        for (String w : windows) {
            if (!BET_WINDOWS.contains(w)) {
                throw new IllegalArgumentException("Bet windows are 30, HT, 60 and 80: not " + w);
            }
        }
        settings.transaction(() -> {
            saveValues("bet-windows", BET_WINDOWS.stream().filter(windows::contains).toList());
            save("bet-windows-picked", "on");
        });
    }

    // ---------------------------------------------------------------- top bar

    /** Stake Bar: the £ stake buttons in the top bar (on unless switched off). */
    public boolean stakeBar() {
        return isOn("stake-bar");
    }

    public void setStakeBar(boolean on) {
        saveOn("stake-bar", on);
    }

    // ---------------------------------------------------------------- match page alerts

    /** Animations: the GOAL!, card, penalty, kick-off / HT / FT banners and the bet window note (on unless off). */
    public boolean animations() {
        return isOn("match-animations");
    }

    public void setAnimations(boolean on) {
        saveOn("match-animations", on);
    }

    /** Sounds: the crowd, whistles and the bet window chime on the match page (on unless off). */
    public boolean sounds() {
        return isOn("match-sounds");
    }

    public void setSounds(boolean on) {
        saveOn("match-sounds", on);
    }

    private void save(String name, String value) {
        settings.save(name, value);
    }

    private java.util.Optional<String> saved(String name) {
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
