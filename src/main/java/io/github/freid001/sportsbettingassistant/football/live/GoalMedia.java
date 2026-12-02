package io.github.freid001.sportsbettingassistant.football.live;

import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.football.GameRepository;
import io.github.freid001.localapp.json.Json;
import io.github.freid001.localapp.store.Store;

/**
 * A game's line-ups and its highlights video, from GOAL API: read as saved (no call), fetched only when asked (the
 * match page's buttons, after their usage pop-ups) or, for line-ups, from the call a followed game already makes for
 * its goalkeepers. Saved once found. Part of LiveService (which it asks for a game's GOAL API id and whether a game's
 * finished).
 */
class GoalMedia {

    private static final Logger log = LoggerFactory.getLogger(GoalMedia.class);

    private final GoalApiClient api;
    private final Store store;
    private final GameRepository games;
    /** Our game's GOAL API fixture id: as linked, else from its day's games (1 call); null if GOAL API hasn't it. */
    private final LongFunction<String> fixtureFor;
    /** Whether a GOAL API fixture is finished (as listed). */
    private final Predicate<String> finished;

    GoalMedia(GoalApiClient api, Store store, GameRepository games, LongFunction<String> fixtureFor, Predicate<String> finished) {
        this.api = api;
        this.store = store;
        this.games = games;
        this.fixtureFor = fixtureFor;
        this.finished = finished;
    }

    /** Line-ups come out about an hour before kick-off: they can be fetched from 90 minutes before. */
    static final Duration LINEUPS_FROM = Duration.ofMinutes(90);

    /**
     * One of our games' line-ups as saved (no API call): {announced, players: [{side, role (start | sub | missing),
     * name, number, position}]}; not in yet: {announced: false, from (when they can be fetched), checkedAt (when last
     * looked for, if ever), calls (what fetching them costs: 1, or 2 when the game's GOAL API id isn't known yet)}.
     * They come in when the game is followed (▶: the keepers' call saves them) or with fetchLineups.
     */
    Map<String, Object> lineups(long game) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> saved = savedLineups(game);
        out.put("announced", !saved.isEmpty());
        if (!saved.isEmpty()) {
            out.put("players", saved);
            return out;
        }
        games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).ifPresent(k -> out.put("from", k.minus(LINEUPS_FROM).toString()));
        store.first("SELECT checked_at FROM game_lineup_reads WHERE game_id = ?", rs -> rs.getString(1), game)
                .ifPresent(c -> out.put("checkedAt", c));
        out.put("calls", games.sourceId(game, GameRepository.GOAL).isPresent() ? 1 : 2);
        return out;
    }

    /**
     * Fetches a game's line-ups now, as asked on the match page (1 GOAL API call, or 2 when its GOAL API id isn't known
     * yet: its day's games first). Saved once in, and never asked for again. Refused more than 90 minutes before kick-off
     * (they're never out by then). Returns what lineups(game) does.
     */
    Map<String, Object> fetchLineups(long game) {
        if (!savedLineups(game).isEmpty()) {
            return lineups(game);
        }
        Instant kickoff = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
        if (kickoff == null) {
            throw new IllegalArgumentException("No such game.");
        }
        if (Instant.now().isBefore(kickoff.minus(LINEUPS_FROM))) {
            throw new IllegalStateException("Line-ups aren't out this early: they come about an hour before kick-off.");
        }
        String id = fixtureFor.apply(game);
        if (id == null) {
            throw new IllegalArgumentException("Couldn't find this game in GOAL API.");
        }
        Map<String, Object> body = api.getJson("/fixtures/" + id + "/lineups", Map.of());
        List<Map<String, Object>> players = MatchTimeline.lineupsOf(body);
        saveLineups(game, players);
        Map<String, Object> out = lineups(game);
        if (players.isEmpty()) {
            // none read from GOAL API's answer: what it said, the start of it (Settings › Debugging and the logs: to see
            // whether they weren't out yet or came in a shape this doesn't read)
            String said = Json.write(body);
            out.put("answer", said.length() > 1500 ? said.substring(0, 1500) + "…" : said);
            log.info("GOAL API line-ups for game {}: none read from {}", game, out.get("answer"));
        }
        return out;
    }

    /** Keeps a game's line-ups (none: not out yet, so only when it was looked). */
    void saveLineups(long game, List<Map<String, Object>> players) {
        store.transaction(() -> {
            store.update("INSERT OR REPLACE INTO game_lineup_reads (game_id, checked_at) VALUES (?, ?)", game, Instant.now().toString());
            if (players.isEmpty()) {
                return;
            }
            store.update("DELETE FROM game_lineups WHERE game_id = ?", game);
            for (int i = 0; i < players.size(); i++) {
                Map<String, Object> p = players.get(i);
                store.update("INSERT INTO game_lineups (game_id, seq, side, role, name, number, position) VALUES (?, ?, ?, ?, ?, ?, ?)",
                        game, i, p.get("side"), p.get("role"), p.get("name"), p.get("number"), p.get("position"));
            }
        });
    }

    /**
     * Each side's starting goalkeeper [home, away] for a followed game: from its saved line-ups (no call), else GOAL
     * API's (1 call), whose whole line-ups are kept for the Players card.
     */
    String[] keepersFor(String fixtureId) {
        Long game = games.game(GameRepository.GOAL, fixtureId).orElse(null);
        List<Map<String, Object>> saved = game == null ? List.of() : savedLineups(game);
        if (saved.isEmpty()) {
            Map<String, Object> body = api.getJson("/fixtures/" + fixtureId + "/lineups", Map.of());
            if (game != null) {
                saveLineups(game, MatchTimeline.lineupsOf(body));
            }
            return MatchTimeline.keepersOf(body);
        }
        String[] gk = new String[2];
        for (Map<String, Object> p : saved) {
            int side = "home".equals(p.get("side")) ? 0 : 1;
            if (gk[side] == null && "start".equals(p.get("role"))
                    && String.valueOf(p.get("position")).toLowerCase(java.util.Locale.ROOT).startsWith("goalkeeper")) {
                gk[side] = Json.text(p.get("name"));
            }
        }
        return gk;
    }

    /** A game's saved line-ups, in GOAL API's order (home's first). */
    List<Map<String, Object>> savedLineups(long game) {
        return store.query("SELECT side, role, name, number, position FROM game_lineups WHERE game_id = ? ORDER BY seq", rs -> {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("side", rs.getString(1));
            p.put("role", rs.getString(2));
            p.put("name", rs.getString(3));
            p.put("number", rs.getString(4));
            p.put("position", rs.getString(5));
            return p;
        }, game);
    }

    /**
     * fetch: false: as saved only (no call); {checkedAt} when looked for before and none came. true: asks GOAL API
     * now (1 call, as asked on the match page), a finished game only.
     */
    Map<String, Object> highlights(String id, boolean fetch) {
        Map<String, Object> out = new LinkedHashMap<>();
        Long game = games.game(GameRepository.GOAL, id).orElse(null);
        Optional<String[]> saved = game == null ? Optional.empty()
                : store.first("SELECT url, title, checked_at FROM game_videos WHERE game_id = ?",
                        rs -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3)}, game);
        if (saved.isPresent() && saved.get()[0] != null && !saved.get()[0].isBlank()) {
            out.put("url", saved.get()[0]);
            out.put("title", saved.get()[1]);
            return out;
        }
        saved.map(x -> x[2]).ifPresent(c -> out.put("checkedAt", c));
        if (!fetch || !finished.test(id)) {
            return out;
        }
        String url = null, title = null;
        try {
            for (Map<String, Object> v : Json.maps(api.getJson("/videos/match/" + id, Map.of()).get("data"))) {
                String u = Json.text(v.get("url"));
                if (u != null && u.startsWith("https://")) {
                    url = u;
                    title = Json.text(v.get("title"));
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API video for {} failed: {}", id, e.getMessage());
            return out;
        }
        if (game != null) {
            store.update("INSERT OR REPLACE INTO game_videos (game_id, url, title, checked_at) VALUES (?, ?, ?, ?)",
                    game, url, title, Instant.now().toString());
        }
        if (url != null) {
            out.put("url", url);
            out.put("title", title);
        }
        return out;
    }
}
