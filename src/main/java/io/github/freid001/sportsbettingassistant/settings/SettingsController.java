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
 * POST /api/settings/refresh              {"matchResult":true,"scope":"favs","markets":["btts"]}: what Refresh Odds fetches
 * POST /api/settings/odds?on=false        the Bookmaker's Off: no odds fetched
 * POST /api/settings/competitions?off=epl the competitions switched off
 * </pre>
 * GET /api/settings gets them too (BettingValues). The declared ones (Stake Bar, Animations, Sounds and Live Data's)
 * are the template's: POST /api/settings/app/{key}?value=...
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
            out.put("refresh", settings.refreshOptions());
            out.put("odds", settings.oddsOn());
        }
    }

    /** The Bookmaker's Off (on=false): no odds are fetched and no Odds API credits spent; saved odds still show. */
    @PostMapping("/api/settings/odds")
    @ResponseBody
    public ResponseEntity<String> odds(@RequestParam boolean on) {
        settings.setOddsOn(on);
        return Json.ok(Map.of("odds", on));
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
