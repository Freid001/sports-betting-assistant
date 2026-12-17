package io.github.freid001.sportsbettingassistant.controller;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Meta;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.OddsPlan;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Refresh Odds as the server decides it (OddsPlan): the page only says which choice was picked in its pop-up. */
@Tag(name = "Football", description = "The Football page: my tournaments, their games with saved odds, team crests, and refreshing odds.")
@RestController
public class RefreshOddsController {

    private final OddsPlan plan;
    private final OddsCacheService cache;

    public RefreshOddsController(OddsPlan plan, OddsCacheService cache) {
        this.plan = plan;
        this.cache = cache;
    }

    @Operation(summary = "Refresh Odds", description = "What Settings says: the match result for each competition with games, "
            + "then the ticked extra markets for each favourite team's match, soonest first. Costs Odds API credits, as "
            + "Settings' Odds API rows list them.",
            parameters = {@Parameter(name = "matchResult", description = "false: What Fits left the match result out", example = "true"),
                          @Parameter(name = "credits", description = "What Fits: the most credits the extra markets may take; none: all", example = "4")})
    @PostMapping("/api/football/refresh-odds")
    public ApiAnswer<OddsAnswers.OddsRefreshed> refreshOdds(@RequestParam(defaultValue = "true") boolean matchResult,
                                                            @RequestParam(required = false) Integer credits) {
        OddsAnswers.OddsRefreshed done = plan.refresh(matchResult, credits);
        int spent = done.results().stream().mapToInt(OddsAnswers.Refreshed::credits).sum()
                + done.extras().stream().mapToInt(OddsAnswers.Extras::credits).sum();
        Meta meta = OddsMeta.spent(cache, spent);
        for (OddsAnswers.Extras x : done.extras()) {
            meta = meta.warn(x.stopped());   // e.g. "Stopped: no credits left"
        }
        return ApiAnswer.of(done, meta);
    }
}
