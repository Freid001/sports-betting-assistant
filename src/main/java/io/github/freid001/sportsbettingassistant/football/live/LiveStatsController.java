package io.github.freid001.sportsbettingassistant.football.live;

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
@RestController
@RequestMapping("/api/football/live")
public class LiveStatsController {

    private final LiveService live;

    public LiveStatsController(LiveService live) {
        this.live = live;
    }

    @GetMapping
    public ResponseEntity<String> state() {
        return Json.ok(live.state());
    }

    @PostMapping("/fixtures")
    public ResponseEntity<String> fixtures(@RequestParam(defaultValue = "false") boolean force) {
        return Json.ok(live.loadFixtures(force));
    }

    @PostMapping("/track")
    public ResponseEntity<String> track(@RequestBody String body) {
        List<String> ids = new ArrayList<>();
        if (Json.parse(body).get("ids") instanceof List<?> l) {
            l.forEach(o -> ids.add(String.valueOf(o)));
        }
        return Json.ok(live.track(ids));
    }

    /** Follow (on=true) or stop following a game from the match page (eventId: its Odds API id); ticked on match day. */
    @PostMapping("/follow")
    public ResponseEntity<String> follow(@RequestParam String eventId, @RequestParam(defaultValue = "true") boolean on) {
        try {
            return Json.ok(on ? live.follow(eventId) : live.unfollow(eventId));
        } catch (IllegalArgumentException e) {
            return Json.message(404, e.getMessage());
        }
    }

    /** Post-Match for many finished games at once: body {"games": [{eventId, home, away}]}. */
    @PostMapping("/post-match")
    public ResponseEntity<String> postMatch(@RequestBody String body) {
        List<java.util.Map<String, Object>> games = Json.maps(Json.parse(body).get("games"));
        return Json.ok(live.postMatch(games));
    }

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

    @GetMapping("/match/{id}")
    public ResponseEntity<String> match(@PathVariable String id) {
        return Json.ok(live.match(id));
    }

    /**
     * Reads a game's official events again: goals, cards, substitutions, commentary and (once) the line-ups'
     * keepers (4-5 GOAL API calls). For a finished game whose Timeline is missing some. Returns the game as /match does.
     */
    @PostMapping("/match/{id}/events")
    public ResponseEntity<String> refreshEvents(@PathVariable String id) {
        return Json.ok(live.refreshEvents(id));
    }

    /** The game's commentary as last read (every minute while it's live): no API call. */
    @GetMapping("/match/{id}/commentary")
    public ResponseEntity<String> commentary(@PathVariable String id) {
        return Json.ok(live.commentary(id));
    }

    /** One of our games' line-ups as saved (its id as the match page's): no API call. */
    @GetMapping("/game/{game}/lineups")
    public ResponseEntity<String> lineups(@PathVariable long game) {
        return Json.ok(live.lineups(game));
    }

    /**
     * Fetches a game's line-ups now (the match page's Fetch Line-ups, after its usage pop-up): 1 GOAL API call, or 2
     * if its GOAL API id isn't known yet. Saved once in. 409 more than 90 minutes before kick-off.
     */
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
    @GetMapping("/match/{id}/highlights")
    public ResponseEntity<String> highlights(@PathVariable String id) {
        return Json.ok(live.highlights(id, false));
    }

    /** Looks for a finished game's highlights video now (the match page's button, after its usage pop-up): 1 call. */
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
