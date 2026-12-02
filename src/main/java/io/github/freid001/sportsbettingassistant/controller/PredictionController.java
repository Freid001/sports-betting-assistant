package io.github.freid001.sportsbettingassistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import io.github.freid001.sportsbettingassistant.repository.PredictionRepository;


/**
 * POST /api/predictions   saves a prediction the page worked out (before kick-off, or at a bet window)
 * GET  /api/predictions   every saved prediction with its result once the game's finished (the accuracy report)
 */
@Tag(name = "Predictions", description = "Saved predictions.")
@RestController
public class PredictionController {

    private final PredictionRepository log;

    /** Whether a prediction was kept (not: a pre-match one after kick-off, a bet window's already kept, unknown teams). */
    public record Saved(boolean saved) {
    }

    /**
     * Every saved prediction, newest first, as the pages sent them (the model's numbers, the recommended bets, the
     * Prediction card's lines), with the game's result once it's finished.
     */
    public record Predictions(List<Map<String, Object>> predictions) {
    }

    public PredictionController(PredictionRepository log) {
        this.log = log;
    }

    @Operation(summary = "Save a prediction")
    @PostMapping("/api/predictions")
    public Saved save(@RequestBody Map<String, Object> body) {
        return new Saved(log.save(body == null ? Map.of() : body, Instant.now()));
    }

    @Operation(summary = "All saved predictions")
    @GetMapping("/api/predictions")
    public Predictions all() {
        return new Predictions(log.all());
    }
}
