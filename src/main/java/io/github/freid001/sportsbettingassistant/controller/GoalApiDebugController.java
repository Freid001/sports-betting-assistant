package io.github.freid001.sportsbettingassistant.controller;

import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

/** A debug tool: try one GOAL API call with your key. Not there at all with local-app.debug.tools: false. */
@RestController
@ConditionalOnProperty(name = "local-app.debug.tools", havingValue = "true", matchIfMissing = true)
public class GoalApiDebugController {

    private final GoalApiClient goal;

    public GoalApiDebugController(GoalApiClient goal) {
        this.goal = goal;
    }

    @Operation(tags = "Debugging", summary = "Try a GOAL API call", description = "For building the app: one GET to GOAL API with your key, answering its JSON and the calls-left headers. Uses 1 call.",
            parameters = {@Parameter(name = "path", description = "A GOAL API path", example = "/fixtures/live")})
    @GetMapping("/api/football/goal-api")
    public ResponseEntity<String> test(@RequestParam String path, @RequestParam Map<String, String> all) {
        return goal.test(path, all);
    }
}
