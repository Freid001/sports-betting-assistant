package io.github.freid001.sportsbettingassistant.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
import io.github.freid001.sportsbettingassistant.service.LiveService;
import io.github.freid001.sportsbettingassistant.vendor.bbc.BbcScraper;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.ExampleObject;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Live Stats (GOAL API). Each answers {"data": ...} (D21); the data is still LiveService's maps (B21).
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

    @Operation(summary = "Games being followed", description = "The followed games, their scores, the GOAL API calls left, and an estimate of what a whole match costs (matchCost). No calls.")
    @GetMapping
    public ApiAnswer<LiveAnswers.LiveState> state() {
        return ApiAnswer.of(live.state());
    }

    @Operation(summary = "Load today's games", description = "1 GOAL API call per competition, reused for 3 hours.", parameters = {@Parameter(name = "force", description = "Load again even if loaded recently", example = "false")})
    @PostMapping("/fixtures")
    public ApiAnswer<LiveAnswers.LiveState> fixtures(@RequestParam(defaultValue = "false") boolean force) {
        return ApiAnswer.of(live.loadFixtures(force));
    }

    @Operation(summary = "Tick games to follow", description = "Saves the list of followed games.", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "GOAL API fixture ids", content = @Content(mediaType = "application/json", schema = @Schema(implementation = Track.class), examples = @ExampleObject(value = "{\"ids\": [\"cmr8a1\", \"cmr8a2\"]}"))))
    @PostMapping("/track")
    public ApiAnswer<LiveAnswers.LiveState> track(@RequestBody Track body) {
        return ApiAnswer.of(live.track(body == null || body.ids() == null ? List.of() : body.ids()));
    }

    /** Follow (on=true) or stop following a game from the match page (eventId: its Odds API id); ticked on match day. */
    @Operation(summary = "Follow or stop following a game", description = "The match page's play button: followed on match day, refreshed straight away if it has kicked off. 404 for a game we don't know.", parameters = {@Parameter(name = "eventId", description = "Our game id, or The Odds API's", example = "60"), @Parameter(name = "on", description = "true: follow; false: stop", example = "true")})
    @PostMapping("/follow")
    public ApiAnswer<LiveAnswers.LiveState> follow(@RequestParam String eventId, @RequestParam(defaultValue = "true") boolean on) {
        try {
            return ApiAnswer.of(on ? live.follow(eventId) : live.unfollow(eventId));
        } catch (IllegalArgumentException e) {
            throw problem(HttpStatus.NOT_FOUND, e);
        }
    }

    /** Post-Match for many finished games at once: body {"games": [{eventId, home, away}]}. */
    @Operation(summary = "Post-match stats for finished games", description = "Many games at once.", requestBody = @io.swagger.v3.oas.annotations.parameters.RequestBody(description = "The games", content = @Content(mediaType = "application/json", schema = @Schema(implementation = PostMatch.class), examples = @ExampleObject(value = "{\"games\": [{\"eventId\": \"60\", \"home\": \"Arsenal\", \"away\": \"Chelsea\"}]}"))))
    @PostMapping("/post-match")
    public ApiAnswer<LiveAnswers.PostMatchDone> postMatch(@RequestBody PostMatch body) {
        List<Map<String, Object>> games = new ArrayList<>();
        for (PostMatch.Game g : body == null || body.games() == null ? List.<PostMatch.Game>of() : body.games()) {
            Map<String, Object> game = new LinkedHashMap<>();
            game.put("gameId", g.gameId());
            game.put("eventId", g.eventId());
            game.put("home", g.home());
            game.put("away", g.away());
            games.add(game);
        }
        return ApiAnswer.of(live.postMatch(games));
    }

    @Operation(summary = "Read a finished game again", description = "Its events and commentary again from GOAL API. 404 for a game we don't know; 503 if GOAL API is down.", parameters = {@Parameter(name = "eventId", description = "Our game id, or The Odds API's", example = "60"), @Parameter(name = "events", description = "Goals, cards, substitutions", example = "true"), @Parameter(name = "commentary", description = "The commentary", example = "true")})
    @PostMapping("/replay")
    public ApiAnswer<LiveAnswers.LiveMatch> replay(@RequestParam String eventId, @RequestParam(defaultValue = "true") boolean events,
                                                 @RequestParam(defaultValue = "true") boolean commentary) {
        try {
            return ApiAnswer.of(live.replay(eventId, events, commentary));
        } catch (IllegalArgumentException e) {
            throw problem(HttpStatus.NOT_FOUND, e);
        } catch (RuntimeException e) {
            throw problem(HttpStatus.SERVICE_UNAVAILABLE, e);
        }
    }

    @Operation(summary = "A game's live stats", description = "Its latest stats and the saved snapshots (30', HT, 60', 80', FT). No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}")
    public ApiAnswer<LiveAnswers.LiveMatch> match(@PathVariable String id) {
        return ApiAnswer.of(live.match(id));
    }

    /**
     * Reads a game's official events again: goals, cards, substitutions, commentary and (once) the line-ups'
     * keepers (4-5 GOAL API calls). For a finished game whose Timeline is missing some. Returns the game as /match does.
     */
    @Operation(summary = "Read a game's events again", description = "Goals, cards, substitutions, commentary and the keepers: 4-5 GOAL API calls. Answers as GET /match/{id}.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @PostMapping("/match/{id}/events")
    public ApiAnswer<LiveAnswers.LiveMatch> refreshEvents(@PathVariable String id) {
        return ApiAnswer.of(live.refreshEvents(id));
    }

    /** The game's commentary as last read (every minute while it's live): no API call. */
    @Operation(summary = "A game's commentary", description = "As last read (every minute while it's live). No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/commentary")
    public ApiAnswer<LiveAnswers.Commentary> commentary(@PathVariable String id) {
        return ApiAnswer.of(live.commentary(id));
    }

    /** One of our games' line-ups as saved (its id as the match page's): no API call. */
    @Operation(summary = "A game's line-ups", description = "As saved. No calls.", parameters = {@Parameter(name = "game", description = "Our game id", example = "60")})
    @GetMapping("/game/{game}/lineups")
    public ApiAnswer<LiveAnswers.Lineups> lineups(@PathVariable long game) {
        return ApiAnswer.of(live.lineups(game));
    }

    /**
     * Fetches a game's line-ups now (the match page's Fetch Line-ups, after its usage pop-up): 1 GOAL API call, or 2
     * if its GOAL API id isn't known yet. Saved once in. 409 more than 90 minutes before kick-off.
     */
    @Operation(summary = "Fetch a game's line-ups now", description = "1 GOAL API call (2 if its GOAL API id isn't known yet). 409 more than 90 minutes before kick-off.", parameters = {@Parameter(name = "game", description = "Our game id", example = "60")})
    @PostMapping("/game/{game}/lineups")
    public ApiAnswer<LiveAnswers.Lineups> fetchLineups(@PathVariable long game) {
        try {
            return ApiAnswer.of(live.fetchLineups(game));
        } catch (IllegalStateException e) {
            throw problem(HttpStatus.CONFLICT, e);
        } catch (IllegalArgumentException e) {
            throw problem(HttpStatus.NOT_FOUND, e);
        } catch (RuntimeException e) {
            throw problem(HttpStatus.SERVICE_UNAVAILABLE, e);
        }
    }

    /** A finished game's highlights video as saved: {url, title}, or {checkedAt} if none came (no API call). */
    @Operation(summary = "A finished game's highlights", description = "As saved: {url, title}, or {checkedAt} if none were found. No calls.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/highlights")
    public ApiAnswer<LiveAnswers.Highlights> highlights(@PathVariable String id) {
        return ApiAnswer.of(live.highlights(id, false));
    }

    /** Looks for a finished game's highlights video now (the match page's button, after its usage pop-up): 1 call. */
    @Operation(summary = "Look for highlights now", description = "1 GOAL API call.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @PostMapping("/match/{id}/highlights")
    public ApiAnswer<LiveAnswers.Highlights> fetchHighlights(@PathVariable String id) {
        return ApiAnswer.of(live.highlights(id, true));
    }

    private BbcScraper bbc;

    @Autowired(required = false)
    public void setBbc(BbcScraper bbc) {
        this.bbc = bbc;
    }

    /**
     * Whether BBC has the game on the radio or TV: {url, station, kind} or {}. No API calls; reads bbc.co.uk only
     * while the game is live (a few times at most), see BbcScraper.
     */
    @Operation(summary = "Is the game on the BBC?", description = "Radio or TV: {url, station, kind}, or {}. Reads bbc.co.uk only while the game is live.", parameters = {@Parameter(name = "id", description = "Our game id", example = "60")})
    @GetMapping("/match/{id}/bbc")
    public ApiAnswer<LiveAnswers.BbcCoverage> bbc(@PathVariable String id) {
        if (bbc == null) {
            return ApiAnswer.of(LiveAnswers.BbcCoverage.NONE);
        }
        LiveAnswers.LiveFixture f = live.match(id).fixture();
        if (f == null) {
            return ApiAnswer.of(bbc.coverage(id, null, null, null, false));
        }
        boolean on = f.live() && !GoalData.isFinished(Map.of("status", String.valueOf(f.status())));
        return ApiAnswer.of(bbc.coverage(id, f.home(), f.away(), f.kickoff(), on));
    }

    /** The games to follow, by GOAL API's fixture id. */
    public record Track(@Schema(description = "GOAL API fixture ids", example = "[\"cmr8a1\", \"cmr8a2\"]") List<String> ids) {
    }

    /** Finished games to read the post-match stats of. */
    public record PostMatch(List<Game> games) {

        /** A finished game: our id (or eventId: ours, or The Odds API's) and the teams as the page names them. */
        public record Game(@Schema(example = "60") String gameId, @Schema(example = "60") String eventId,
                           @Schema(example = "Arsenal") String home,
                           @Schema(example = "Chelsea") String away) {
        }
    }

    /** An error answer (a Problem Detail) with this status, saying why. */
    private static ErrorResponseException problem(HttpStatus status, RuntimeException e) {
        return new ErrorResponseException(status, ProblemDetail.forStatusAndDetail(status, e.getMessage()), e);
    }
}
