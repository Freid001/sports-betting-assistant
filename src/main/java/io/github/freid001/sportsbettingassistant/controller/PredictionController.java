package io.github.freid001.sportsbettingassistant.controller;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Page;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import io.github.freid001.sportsbettingassistant.repository.PredictionRepository;


/**
 * POST /api/predictions   saves a prediction the page worked out (before kick-off, or at a bet window)
 * GET  /api/predictions   the saved predictions, a page at a time, with each result once the game's finished (the accuracy report)
 */
@Tag(name = "Predictions", description = "Saved predictions.")
@RestController
public class PredictionController {

    private final PredictionRepository log;

    /** Whether a prediction was kept (not: a pre-match one after kick-off, a bet window's already kept, unknown teams). */
    public record Saved(boolean saved) {
    }

    public PredictionController(PredictionRepository log) {
        this.log = log;
    }

    @Operation(summary = "Save a prediction")
    @PostMapping("/api/predictions")
    public ApiAnswer<Saved> save(@RequestBody Map<String, Object> body) {
        return ApiAnswer.of(new Saved(log.save(body == null ? Map.of() : body, Instant.now())));
    }

    /**
     * The saved predictions, newest first, a page at a time: each as the page sent it (the model's numbers, the
     * recommended bets, the Prediction card's lines), with the game's result once it's finished.
     */
    @Operation(summary = "Saved predictions, a page at a time", description = "Newest first, each with the game's result once it's finished.",
            parameters = {@Parameter(name = "pageIndex", description = "From 1", example = "1"),
                    @Parameter(name = "itemsPerPage", description = "1 to 500", example = "500")})
    @GetMapping("/api/predictions")
    public ApiAnswer<Page<Map<String, Object>>> all(@RequestParam(defaultValue = "1") int pageIndex,
                                                    @RequestParam(defaultValue = "500") int itemsPerPage) {
        Page.check(pageIndex, itemsPerPage);
        return ApiAnswer.of(Page.of(log.all(), pageIndex, itemsPerPage));
    }
}
