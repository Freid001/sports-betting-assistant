package io.github.freid001.sportsbettingassistant.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.freid001.localapp.json.Json;
import io.github.freid001.sportsbettingassistant.service.LiveService;
import io.github.freid001.sportsbettingassistant.vendor.bbc.BbcCoverage;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;

/**
 * Live Stats (GOAL API).
 * GET  /api/football/live              ticked games, scores, calls left (no API calls)
 * POST /api/football/live/fixtures     load today's games (1 call per competition, reused 3 hours)
 * POST /api/football/live/track        {"ids":[...]} save the ticked games
 * GET  /api/football/live/match/{id}   one game's latest stats and snapshots (no API calls)
 * GET  /api/football/live/game/{game}/lineups   one of our games' line-ups as saved (no API calls)
 * POST /api/football/live/game/{game}/lineups   fetch them now (1 call; 2 if its GOAL API id isn't known yet)
 * POST /api/football/live/replay       Post-Match: a finished game's stats (1 call); &events: its goals, cards and subs (3),
 *                                      &commentary: its commentary (1); its day's games first (1) if it wasn't saved:
 *                                      ?tournament=epl&date=2026-11-21&kickoff=...&home=...&away=...
 */
@Tag(name = "Live", description = "Following games live (GOAL API): scores, stats, timeline, commentary, line-ups and highlights. Reading what's saved is free; refreshes use GOAL API calls.")
@RestController
@RequestMapping("/api/football/live")
public class LiveStatsController {

    private final LiveService live;

    public LiveStatsController(LiveService live) {
        this.live = live;
    }

    @Operation(summary = "Games being followed", description = "The followed games, their scores, and the GOAL API calls left. No calls.")
    @GetMapping
    public ResponseEntity<String> state() {
        return Json.ok(live.state());
    }

    @Operation(summary = "Load today's games", description = "1 GOAL API call per competition, reused for 3 hours.", parameters = {@Parameter(name = "force", description = "Load again even if loaded recently", example = "false")})
    @PostMapping("/fixtures")
    public ResponseEntity<String> fixtures(@RequestParam(defaultValue = "false") boolean force) {
        return Json.ok(live.loadFixtures(force));
    }

    @Operation(summary = "Tick games to follow", description = "Saves the list of followed games.", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "GOAL API fixture ids", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json", examples = @io.swagger.v3.oas.annotations.media.ExampleObject(value = "{\"ids\": [\"cmr8a1\", \"cmr8a2\"]}"))))
    @PostMapping("/track")
    public ResponseEntity<String> track(@RequestBody String body) {
        List<String> ids = new ArrayList<>();
        if (Json.parse(body).get("ids") instanceof List<?> l) {
            l.forEach(o -> ids.add(String.valueOf(o)));
        }
        return Json.ok(live.track(ids));
    }

    /** Follow (on=true) or stop following a game from the match page (eventId: its Odds API id); ticked on match day. */
    @Operation(summary = "Follow or stop following a game", description = "The match page's play button: followed on match day, refreshed straight away if it has kicked off. 404 for a game we don't know.", parameters = {@Parameter(name = "eventId", description = "Our game id, or The Odds API's", example = "60"), @Parameter(name = "on", description = "true: follow; false: stop", example = "true")})
    @PostMapping("/follow")
    public ResponseEntity<String> follow(@RequestParam String eventId, @RequestParam(defaultValue = "true") boolean on) {
        try {
            return Json.ok(on ? live.follow(eventId) : live.unfollow(eventId));
        } catch (IllegalArgumentException e) {
            return Json.message(404, e.getMessage());
        }
    }

    /** Post-Match for many finished games at once: body {"games": [{eventId, home, away}]}. */
    @Operation(summary = "Post-match stats for finished games", description = "Many games at once.", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "The games", content = @io.swagger.v3.oas.annotations.media.Content(mediaType = "application/json", examples = @io.swagger.v3.oas.annotations.media.ExampleObject(value = "{\"games\": [{\"eventId\": \"60\", \"home\": \"Arsenal\", \"away\": \"Chelsea\"}]}"))))
    @PostMapping("/post-match")
    public ResponseEntity<String> postMatch(@RequestBody String body) {
        List<java.util.Map<String, Object>> games = Json.maps(Json.parse(body).get("games"));
        return Json.ok(live.postMatch(games));
    }

    @Operation(summary = "Read a finished game again", description = "Its events and commentary again from GOAL API. 404 for a game we don't know; 503 if GOAL API is down.", parameters = {@Parameter(name = "eventId", description = "Our game id, or The Odds API's", example = "60"), @Parameter(name = "events", description = "Goals, cards, substitutions", example = "true"), @Parameter(name = "commentary", description = "The commentary", example = "true")})
    @PostMapping("/replay")
    public ResponseEntity<String> replay(@RequestParam String eventId, @RequestParam(defaultValue = "true") boolean events,
                                         @RequestParam(defaultValue = "true") boolean commentary) {
        try {
            return Json.ok(live.replay(eventId, events, commentary));
        } catch (IllegalArgumentException e) {
            return Json.message(404, e.getMessage());
        } catch (RuntimeException e) {
            return Json.message(503, e.getMessage());
        }
    }

    @Operation(summary = "A game's live stats", description = "Its latest stats and the saved snapshots (30', HT, 60', 80', FT). No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}")
    public ResponseEntity<String> match(@PathVariable String id) {
        return Json.ok(live.match(id));
    }

    /**
     * Reads a game's official events again: goals, cards, substitutions, commentary and (once) the line-ups'
     * keepers (4-5 GOAL API calls). For a finished game whose Timeline is missing some. Returns the game as /match does.
     */
    @Operation(summary = "Read a game's events again", description = "Goals, cards, substitutions, commentary and the keepers: 4-5 GOAL API calls. Answers as GET /match/{id}.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @PostMapping("/match/{id}/events")
    public ResponseEntity<String> refreshEvents(@PathVariable String id) {
        return Json.ok(live.refreshEvents(id));
    }

    /** The game's commentary as last read (every minute while it's live): no API call. */
    @Operation(summary = "A game's commentary", description = "As last read (every minute while it's live). No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/commentary")
    public ResponseEntity<String> commentary(@PathVariable String id) {
        return Json.ok(live.commentary(id));
    }

    /** One of our games' line-ups as saved (its id as the match page's): no API call. */
    @Operation(summary = "A game's line-ups", description = "As saved. No calls.", parameters = {@Parameter(name = "game", description = "Our game id", example = "60")})
    @GetMapping("/game/{game}/lineups")
    public ResponseEntity<String> lineups(@PathVariable long game) {
        return Json.ok(live.lineups(game));
    }

    /**
     * Fetches a game's line-ups now (the match page's Fetch Line-ups, after its usage pop-up): 1 GOAL API call, or 2
     * if its GOAL API id isn't known yet. Saved once in. 409 more than 90 minutes before kick-off.
     */
    @Operation(summary = "Fetch a game's line-ups now", description = "1 GOAL API call (2 if its GOAL API id isn't known yet). 409 more than 90 minutes before kick-off.", parameters = {@Parameter(name = "game", description = "Our game id", example = "60")})
    @PostMapping("/game/{game}/lineups")
    public ResponseEntity<String> fetchLineups(@PathVariable long game) {
        try {
            return Json.ok(live.fetchLineups(game));
        } catch (IllegalStateException e) {
            return Json.message(409, e.getMessage());
        } catch (IllegalArgumentException e) {
            return Json.message(404, e.getMessage());
        } catch (RuntimeException e) {
            return Json.message(503, e.getMessage());
        }
    }

    /** A finished game's highlights video as saved: {url, title}, or {checkedAt} if none came (no API call). */
    @Operation(summary = "A finished game's highlights", description = "As saved: {url, title}, or {checkedAt} if none were found. No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/highlights")
    public ResponseEntity<String> highlights(@PathVariable String id) {
        return Json.ok(live.highlights(id, false));
    }

    /** Looks for a finished game's highlights video now (the match page's button, after its usage pop-up): 1 call. */
    @Operation(summary = "Look for highlights now", description = "1 GOAL API call.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @PostMapping("/match/{id}/highlights")
    public ResponseEntity<String> fetchHighlights(@PathVariable String id) {
        return Json.ok(live.highlights(id, true));
    }

    private BbcCoverage bbc;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    public void setBbc(BbcCoverage bbc) {
        this.bbc = bbc;
    }

    /**
     * Whether BBC has the game on the radio or TV: {url, station, kind} or {}. No API calls; reads bbc.co.uk only
     * while the game is live (a few times at most), see BbcCoverage.
     */
    @Operation(summary = "Is the game on the BBC?", description = "Radio or TV: {url, station, kind}, or {}. Reads bbc.co.uk only while the game is live.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/bbc")
    public ResponseEntity<String> bbc(@PathVariable String id) {
        if (bbc == null) {
            return Json.ok(java.util.Map.of());
        }
        java.util.Map<String, Object> f = Json.map(live.match(id).get("fixture"));
        boolean on = Json.yes(f.get("live")) && !GoalData.isFinished(f);
        return Json.ok(bbc.coverage(id, Json.text(f.get("home")), Json.text(f.get("away")), Json.text(f.get("kickoff")), on));
    }
}
