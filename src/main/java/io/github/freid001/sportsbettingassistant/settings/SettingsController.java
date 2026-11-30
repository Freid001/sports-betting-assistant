package io.github.freid001.sportsbettingassistant.settings;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import io.github.freid001.localapp.json.Json;
import io.github.freid001.localapp.settings.SettingsValues;

/**
 * The app's own settings on the Setup and Settings pages (the template's SettingsController does the rest: the
 * pages, keys, theme, reset and storage):
 * <pre>
 * POST /api/settings/stake-bar?on=false   shows or hides the Stake Bar (the top bar's £ stake buttons)
 * POST /api/settings/animations?on=false  the match page's banners (GOAL!, cards, kick-off / HT / FT...) on or off
 * POST /api/settings/sounds?on=false      the match page's sounds (crowd, whistles, chime) on or off
 * POST /api/settings/refresh              {"matchResult":true,"scope":"favs","markets":["btts"]}: what Refresh Odds fetches
 * POST /api/settings/live-refresh?minutes=2   how often followed games are refreshed (1, 2, 5 or 10; 0: off)
 * POST /api/settings/live-commentary?on=false  a live game's commentary read at each live refresh, or not
 * POST /api/settings/odds?on=false        the Bookmaker's Off: no odds fetched
 * POST /api/settings/live-odds?on=false   in-play odds at each timeline point of a followed game, or not
 * POST /api/settings/bet-windows?windows=30,HT   which bet windows fetch them (none: empty)
 * POST /api/settings/competitions?off=epl the competitions switched off
 * </pre>
 * GET /api/settings gets them too (BettingValues).
 */
@Controller
public class SettingsController {

    private final SettingsService settings;

    public SettingsController(SettingsService settings) {
        this.settings = settings;
    }

    /** The app's settings in GET /api/settings (next to the template's keys, theme and themes). */
    @Component
    public static class BettingValues implements SettingsValues {
        private final SettingsService settings;

        public BettingValues(SettingsService settings) {
            this.settings = settings;
        }

        @Override
        public void addTo(Map<String, Object> out) {
            out.put("stakeBar", settings.stakeBar());
            out.put("animations", settings.animations());
            out.put("sounds", settings.sounds());
            out.put("refresh", settings.refreshOptions());
            out.put("liveRefresh", settings.liveRefreshMinutes());
            out.put("liveCommentary", settings.liveCommentary());
            out.put("liveOdds", settings.liveOdds());
            out.put("odds", settings.oddsOn());
            out.put("betWindows", settings.betWindows());
        }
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

}
