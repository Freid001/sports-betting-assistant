package io.github.freid001.sportsbettingassistant.controller;

import java.util.Map;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.swagger.v3.oas.annotations.media.Schema;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;

/** A debug tool: try one GOAL API call with your key. Not there at all with local-app.debug.tools: false. */
@RestController
@ConditionalOnProperty(name = "local-app.debug.tools", havingValue = "true", matchIfMissing = true)
public class GoalApiDebugController {

    private final GoalApiClient goal;

    /** GOAL API's answer to one call: its status, its JSON (text if it isn't JSON), and its calls-left headers. */
    public record Tried(@Schema(example = "200") int status,
                        @Schema(description = "GOAL API's JSON, as it sent it") JsonNode body,
                        @Schema(description = "Its X-RateLimit headers") Map<String, String> rateLimit) {
    }

    public GoalApiDebugController(GoalApiClient goal) {
        this.goal = goal;
    }

    @Operation(tags = "Debugging", summary = "Try a GOAL API call", description = "For building the app: one GET to GOAL API with your key, answering its status, JSON and calls-left headers. Uses 1 call.",
            parameters = {@Parameter(name = "path", description = "A GOAL API path", example = "/fixtures/live")})
    @GetMapping("/api/football/goal-api")
    public ApiAnswer<Tried> test(@RequestParam String path, @RequestParam Map<String, String> all) {
        GoalApiClient.Tried t = goal.test(path, all);
        JsonNode body;
        try {
            body = JsonMapper.shared().readTree(t.body());
        } catch (RuntimeException e) {
            body = JsonMapper.shared().valueToTree(t.body());   // not JSON: as text
        }
        return ApiAnswer.of(new Tried(t.status(), body, t.rateLimit()));
    }
}
