package io.github.freid001.sportsbettingassistant.predictions;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.time.Instant;
import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import io.github.freid001.localapp.json.Json;

/**
 * POST /api/predictions   saves a prediction the page worked out (before kick-off, or at a bet window)
 * GET  /api/predictions   every saved prediction with its result once the game's finished (the accuracy report)
 */
@Tag(name = "Predictions", description = "Saved predictions.")
@RestController
public class PredictionController {

    private final PredictionRepository log;

    public PredictionController(PredictionRepository log) {
        this.log = log;
    }

    @Operation(summary = "Save a prediction")
    @PostMapping("/api/predictions")
    public ResponseEntity<String> save(@RequestBody String body) {
        boolean saved = log.save(Json.parse(body), Instant.now());
        return Json.ok(Map.of("saved", saved));
    }

    @Operation(summary = "All saved predictions")
    @GetMapping("/api/predictions")
    public ResponseEntity<String> all() {
        return Json.ok(Map.of("predictions", log.all()));
    }
}
