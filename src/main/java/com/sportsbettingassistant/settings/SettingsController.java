package com.sportsbettingassistant.settings;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import com.sportsbettingassistant.football.live.GoalApiClient;
import com.sportsbettingassistant.json.Json;
import com.sportsbettingassistant.odds.OddsApiClient;

/**
 * GET  /settings                          the Settings page
 * GET  /api/settings                      keys (for the page's masked boxes), theme and the themes to pick from
 * POST /api/settings/keys/{name}          {"key":"..."} saves a key ("" removes it)
 * POST /api/settings/keys/{name}         saves a key once it's been tried (not kept if it doesn't work); "" removes it
 * POST /api/settings/keys/{name}/check    tries the key: The Odds API's sports list (free), GOAL API (1 call)
 * POST /api/settings/theme?key=black      picks a theme
 * POST /api/settings/stake-bar?on=false   shows or hides the Stake Bar (the top bar's £ stake buttons)
 * POST /api/settings/animations?on=false  the match page's banners (GOAL!, cards, kick-off / HT / FT...) on or off
 * POST /api/settings/sounds?on=false      the match page's sounds (crowd, whistles, chime) on or off
 * POST /api/settings/refresh              {"matchResult":true,"scope":"favs","markets":["btts"]}: what Refresh Odds fetches
 * POST /api/settings/live-refresh?minutes=2   how often followed games are refreshed (1, 2, 5 or 10; 0: off)
 * POST /api/settings/live-commentary?on=false  a live game's commentary read at each live refresh, or not
 * POST /api/settings/live-odds?on=false   in-play odds at each timeline point of a followed game, or not
 * POST /api/settings/bet-windows?windows=30,HT   which bet windows fetch them (none: empty)
 */
@Controller
public class SettingsController {

    private final SettingsService settings;
    private final OddsApiClient odds;
    private final GoalApiClient goal;

    public SettingsController(SettingsService settings, OddsApiClient odds, GoalApiClient goal) {
        this.settings = settings;
        this.odds = odds;
        this.goal = goal;
    }

    private StorageService storage;   // the Storage card: where the database file is

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setStorage(StorageService storage) {
        this.storage = storage;
    }

    /** Storage: the database file in use, its size, and the location saved for the next start (if different). */
    @GetMapping("/api/settings/storage")
    @ResponseBody
    public ResponseEntity<String> storage() {
        return Json.ok(storage.status());
    }

    /** Storage: deletes all the app's data (an empty database in its place). The page asks first. */
    /** Clear Data: empties the data now, but not the keys, settings or favourites (a backup copy first). */
    @PostMapping("/api/settings/storage/clear")
    @ResponseBody
    public ResponseEntity<String> clearData() {
        return Json.ok(storage.clear());
    }

    @PostMapping("/api/settings/storage/delete")
    @ResponseBody
    public ResponseEntity<String> deleteStorage() {
        Map<String, Object> out = new LinkedHashMap<>(storage.delete());
        settings.saveDefaultsIfNew();   // the empty database gets the defaults (application.yaml's settings.defaults)
        out.put("ready", settings.ready());
        return Json.ok(out);
    }

    /** Storage: keep everything in this .db file ({"path": "..."}): a new one gets a copy of the data and is used now. */
    /** Storage's quick places: Documents (recommended) and OneDrive (if this computer has it). */
    @GetMapping("/api/settings/storage/places")
    @ResponseBody
    public ResponseEntity<String> storagePlaces() {
        return Json.ok(Map.of("places", storage.places()));
    }

    /** The in-app folder browser: a folder's subfolders and .db files ({@code dir} blank: home). */
    @GetMapping("/api/settings/storage/folders")
    @ResponseBody
    public ResponseEntity<String> storageFolders(@RequestParam(defaultValue = "") String dir) {
        return Json.ok(storage.folders(dir));
    }

    /** The folder browser's New folder. */
    @PostMapping("/api/settings/storage/folders")
    @ResponseBody
    public ResponseEntity<String> newStorageFolder(@RequestParam String dir, @RequestParam String name) {
        return Json.ok(Map.of("dir", storage.newFolder(dir, name)));
    }

    @PostMapping("/api/settings/storage")
    @ResponseBody
    public ResponseEntity<String> moveStorage(@RequestBody String body) {
        Map<String, Object> out = new LinkedHashMap<>(storage.choose(Json.text(Json.parse(body).get("path"))));
        if (Boolean.TRUE.equals(out.get("opened"))) {
            settings.reread();   // an existing database opened now: its theme, keys... from it
        }
        out.putAll(storage.status());
        out.put("ready", settings.ready());
        return Json.ok(out);
    }

    /** Settings; a new install (not set up yet) gets the Setup page instead. */
    @GetMapping("/settings")
    public String page() {
        return settings.ready() ? "settings" : "redirect:/setup";
    }

    /** Setup: a new install's three steps (General, Storage, API Keys); once set up, it's Settings. */
    @GetMapping("/setup")
    public String setup() {
        return settings.ready() ? "redirect:/settings" : "setup";
    }

    @GetMapping("/api/settings")
    @ResponseBody
    public ResponseEntity<String> get() {
        List<Map<String, Object>> keys = new ArrayList<>();
        SettingsService.KEYS.forEach(k -> keys.add(settings.keyStatus(k.name())));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("keys", keys);
        out.put("ready", settings.ready());
        out.put("keysSet", settings.keysSet());
        out.put("theme", settings.theme().key());
        out.put("stakeBar", settings.stakeBar());
        out.put("animations", settings.animations());
        out.put("sounds", settings.sounds());
        out.put("refresh", settings.refreshOptions());
        out.put("liveRefresh", settings.liveRefreshMinutes());
        out.put("liveCommentary", settings.liveCommentary());
        out.put("liveOdds", settings.liveOdds());
        out.put("odds", settings.oddsOn());
        out.put("betWindows", settings.betWindows());
        List<Map<String, Object>> themes = new ArrayList<>();
        SettingsService.THEMES.forEach(t -> themes.add(t.toMap()));   // as maps: Json.write doesn't write records
        out.put("themes", themes);
        return Json.ok(out);
    }

    @PostMapping("/api/settings/keys/{name}")
    @ResponseBody
    public ResponseEntity<String> saveKey(@PathVariable String name, @RequestBody String body) {
        String key = Json.text(Json.parse(body).get("key"));
        if (key != null && !key.isBlank()) {
            // tried first (The Odds API: free; GOAL API: 1 call): a key that doesn't work isn't kept
            String before = settings.apiKey(name);
            settings.setApiKey(name, key);
            Map<String, Object> works = tryKey(name);
            if (!Boolean.TRUE.equals(works.get("ok"))) {
                settings.setApiKey(name, before);
                return Json.message(422, "That key didn't work, so it wasn't saved: " + works.get("message"));
            }
        } else {
            settings.setApiKey(name, key);   // removed
        }
        Map<String, Object> out = new LinkedHashMap<>(settings.keyStatus(name));
        out.put("ready", settings.ready());
        return Json.ok(out);
    }

    @PostMapping("/api/settings/keys/{name}/check")
    @ResponseBody
    public ResponseEntity<String> checkKey(@PathVariable String name) {
        return Json.ok(tryKey(name));
    }

    /** Tries the saved key: {ok, message, left}. The Odds API's sports list (free); GOAL API: 1 call. */
    private Map<String, Object> tryKey(String name) {
        SettingsService.find(name);
        Map<String, Object> out = new LinkedHashMap<>();
        try {
            if ("odds-api".equals(name)) {
                ResponseEntity<String> res = odds.get("/sports", Map.of());
                out.put("ok", res.getStatusCode().is2xxSuccessful());
                out.put("message", res.getStatusCode().is2xxSuccessful() ? "Key works." : message(res.getBody()));
                out.put("left", res.getHeaders().getFirst("x-requests-remaining"));
            } else {
                goal.getJson("/leagues", Map.of("limit", "1"));
                out.put("ok", true);
                out.put("message", "Key works.");
                out.put("left", goal.usage().get("remaining"));
            }
        } catch (RuntimeException e) {
            out.put("ok", false);
            out.put("message", e.getMessage());
        }
        return out;
    }

    /** Reset Settings: every setting back to the defaults (the API keys, favourites and data stay). */
    @PostMapping("/api/settings/reset")
    @ResponseBody
    public ResponseEntity<String> reset() {
        settings.resetToDefaults();
        return Json.ok(Map.of("reset", true));
    }

    @PostMapping("/api/settings/theme")
    @ResponseBody
    public ResponseEntity<String> theme(@RequestParam String key) {
        settings.setTheme(key);
        return Json.ok(Map.of("theme", key));
    }

    @PostMapping("/api/settings/animations")
    @ResponseBody
    public ResponseEntity<String> animations(@RequestParam boolean on) {
        settings.setAnimations(on);
        return Json.ok(Map.of("animations", on));
    }

    @PostMapping("/api/settings/sounds")
    @ResponseBody
    public ResponseEntity<String> sounds(@RequestParam boolean on) {
        settings.setSounds(on);
        return Json.ok(Map.of("sounds", on));
    }

    @PostMapping("/api/settings/stake-bar")
    @ResponseBody
    public ResponseEntity<String> stakeBar(@RequestParam boolean on) {
        settings.setStakeBar(on);
        return Json.ok(Map.of("stakeBar", on));
    }

    @PostMapping("/api/settings/live-refresh")
    @ResponseBody
    public ResponseEntity<String> liveRefresh(@RequestParam int minutes) {
        settings.setLiveRefreshMinutes(minutes);
        return Json.ok(Map.of("liveRefresh", minutes));
    }

    @PostMapping("/api/settings/live-commentary")
    @ResponseBody
    public ResponseEntity<String> liveCommentary(@RequestParam boolean on) {
        settings.setLiveCommentary(on);
        return Json.ok(Map.of("liveCommentary", on));
    }

    /** The Bookmaker's Off (on=false): no odds are fetched and no Odds API credits spent; saved odds still show. */
    @PostMapping("/api/settings/odds")
    @ResponseBody
    public ResponseEntity<String> odds(@RequestParam boolean on) {
        settings.setOddsOn(on);
        return Json.ok(Map.of("odds", on));
    }

    @PostMapping("/api/settings/live-odds")
    @ResponseBody
    public ResponseEntity<String> liveOdds(@RequestParam boolean on) {
        settings.setLiveOdds(on);
        return Json.ok(Map.of("liveOdds", on));
    }

    @PostMapping("/api/settings/bet-windows")
    @ResponseBody
    public ResponseEntity<String> betWindows(@RequestParam(defaultValue = "") String windows) {
        List<String> picked = windows.isBlank() ? List.of() : List.of(windows.split(","));
        settings.setBetWindows(picked);
        return Json.ok(Map.of("betWindows", settings.betWindows()));
    }

    /** Competitions switched off (API sport keys, comma-separated; empty: all on). */
    @PostMapping("/api/settings/competitions")
    @ResponseBody
    public ResponseEntity<String> competitions(@RequestParam(defaultValue = "") String off) {
        List<String> list = off.isBlank() ? List.of() : List.of(off.split(","));
        settings.setCompetitionsOff(list);
        return Json.ok(Map.of("off", settings.competitionsOff()));
    }

    @PostMapping("/api/settings/refresh")
    @ResponseBody
    public ResponseEntity<String> refresh(@RequestBody String body) {
        Map<String, Object> in = Json.parse(body);
        List<String> markets = new ArrayList<>();
        if (in.get("markets") instanceof List<?> list) {
            list.forEach(m -> markets.add(String.valueOf(m)));
        }
        settings.setRefreshOptions(!Boolean.FALSE.equals(in.get("matchResult")), String.valueOf(in.get("scope")), markets);
        return Json.ok(settings.refreshOptions());
    }

    private static String message(String body) {
        String m = body == null ? null : Json.text(Json.parse(body).get("message"));
        return m != null ? m : "The API refused the key.";
    }
}
