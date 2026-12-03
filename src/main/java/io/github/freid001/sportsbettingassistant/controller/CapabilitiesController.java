package io.github.freid001.sportsbettingassistant.controller;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Items;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Which of the app's capabilities have a provider, and whether it can be asked now (e.g. its key is saved). */
@Tag(name = "Capabilities", description = "Where each capability (odds today; stats and live later) comes from.")
@RestController
public class CapabilitiesController {

    /** One capability: its provider, and whether it's ready to be asked. */
    public record Capability(@Schema(example = "odds") String capability,
                             @Schema(example = "The Odds API") String provider,
                             @Schema(description = "Its key is saved, so it can be asked") boolean ready) {
    }

    private final OddsProvider odds;

    public CapabilitiesController(OddsProvider odds) {
        this.odds = odds;
    }

    @Operation(summary = "Where each capability comes from", description = "Today: odds. No calls are made.")
    @GetMapping("/api/capabilities")
    public ApiAnswer<Items<Capability>> capabilities() {
        return ApiAnswer.of(Items.of(List.of(new Capability("odds", odds.name(), odds.ready()))));
    }
}
