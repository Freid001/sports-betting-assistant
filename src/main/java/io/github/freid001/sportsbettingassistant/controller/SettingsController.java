package io.github.freid001.sportsbettingassistant.controller;

import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.model.SettingsValues;
import io.github.freid001.sportsbettingassistant.service.SettingsService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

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
@Tag(name = "Settings")
@Controller
public class SettingsController {

    private final SettingsService settings;

    /** The Bookmaker on or off. */
    public record OddsOn(@Schema(description = "Off: no odds fetched", example = "true") boolean odds) {
    }

    /** The competitions switched off. */
    public record CompetitionsOff(@Schema(description = "Sport keys", example = "[\"soccer_uefa_nations_league\"]") List<String> off) {
    }

    /** What Refresh Odds should fetch, as sent (scope: off, favs or all). */
    public record NewRefreshOptions(@Schema(example = "true") Boolean matchResult,
                                    @Schema(description = "off, favs or all", example = "favs") String scope,
                                    @Schema(example = "[\"btts\"]") List<String> markets) {
    }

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
            out.put("oddsKey", settings.oddsKey());   // no Odds API key: odds off, the pages say how to turn them on
        }
    }

    /** The Bookmaker's Off (on=false): no odds are fetched and no Odds API credits spent; saved odds still show. */
    @Operation(summary = "Bookmaker on or off", description = "Off: no odds are fetched and no Odds API credits spent; saved odds still show.", parameters = {@Parameter(name = "on", description = "true or false", example = "true")})
    @PostMapping("/api/settings/odds")
    @ResponseBody
    public ApiAnswer<OddsOn> odds(@RequestParam boolean on) {
        settings.setOddsOn(on);
        return ApiAnswer.of(new OddsOn(on));
    }

    /** Competitions switched off (API sport keys, comma-separated; empty: all on). */
    @Operation(summary = "Switch competitions off", description = "Those switched off are left out of the pages and refreshes.", parameters = {@Parameter(name = "off", description = "Sport keys, comma-separated (blank: all on)", example = "soccer_uefa_nations_league")})
    @PostMapping("/api/settings/competitions")
    @ResponseBody
    public ApiAnswer<CompetitionsOff> competitions(@RequestParam(defaultValue = "") String off) {
        List<String> list = off.isBlank() ? List.of() : List.of(off.split(","));
        settings.setCompetitionsOff(list);
        return ApiAnswer.of(new CompetitionsOff(settings.competitionsOff()));
    }

    @Operation(summary = "Refresh Odds options", description = "What Refresh Odds fetches: the match result, and the extra markets for all games or favourites only.", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "The options (scope: off, favs or all)", content = @Content(mediaType = "application/json", schema = @Schema(implementation = NewRefreshOptions.class), examples = @ExampleObject(value = "{\"matchResult\": true, \"scope\": \"favs\", \"markets\": [\"btts\"]}"))))
    @PostMapping("/api/settings/refresh")
    @ResponseBody
    public ApiAnswer<SettingsService.RefreshOptions> refresh(@RequestBody NewRefreshOptions in) {
        if (in == null) {
            throw new IllegalArgumentException("No options sent");
        }
        settings.setRefreshOptions(!Boolean.FALSE.equals(in.matchResult()), String.valueOf(in.scope()),
                in.markets() == null ? List.of() : in.markets());
        return ApiAnswer.of(settings.refreshOptions());
    }

}
