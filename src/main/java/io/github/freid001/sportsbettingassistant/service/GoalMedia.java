package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.LongFunction;
import java.util.function.Predicate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;

/**
 * A game's line-ups and its highlights video, from GOAL API: read as saved (no call), fetched only when asked (the
 * match page's buttons, after their usage pop-ups) or, for line-ups, from the call a followed game already makes for
 * its goalkeepers. Saved once found. Part of LiveService (which it asks for a game's GOAL API id and whether a game's
 * finished).
 */
class GoalMedia {

    private static final Logger log = LoggerFactory.getLogger(GoalMedia.class);

    /** Steward's GoalEndpoints: line-ups and highlights are checked, counted, saved (GoalSavers) and logged. */
    private final GoalEndpoints goal;
    private final MediaRepository media;
    private final GameRepository games;
    /** Our game's GOAL API fixture id: as linked, else from its day's games (1 call); null if GOAL API hasn't it. */
    private final LongFunction<String> fixtureFor;
    /** Whether a GOAL API fixture is finished (as listed). */
    private final Predicate<String> finished;

    GoalMedia(GoalEndpoints goal, MediaRepository media, GameRepository games, LongFunction<String> fixtureFor,
              Predicate<String> finished) {
        this.goal = goal;
        this.media = media;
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
    LiveAnswers.Lineups lineups(long game) {
        List<Map<String, Object>> saved = savedLineups(game);
        if (!saved.isEmpty()) {
            return new LiveAnswers.Lineups(true, saved.stream().map(p -> new LiveAnswers.LineupPlayer(JsonMaps.text(p.get("side")),
                    JsonMaps.text(p.get("role")), JsonMaps.text(p.get("name")), JsonMaps.text(p.get("number")),
                    JsonMaps.text(p.get("position")))).toList(), null, null, null, null);
        }
        String from = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).map(k -> k.minus(LINEUPS_FROM).toString()).orElse(null);
        return new LiveAnswers.Lineups(false, null, from, media.lineupsCheckedAt(game).orElse(null),
                games.sourceId(game, GameRepository.GOAL).isPresent() ? 1 : 2, null);
    }

    /**
     * Fetches a game's line-ups now, as asked on the match page (1 GOAL API call, or 2 when its GOAL API id isn't known
     * yet: its day's games first). Saved once in, and never asked for again. Refused more than 90 minutes before kick-off
     * (they're never out by then). Returns what lineups(game) does.
     */
    LiveAnswers.Lineups fetchLineups(long game) {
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
        Map<String, Object> body = goal.lineups(id);                  // saved by GoalSavers.Lineups
        List<Map<String, Object>> players = MatchTimeline.lineupsOf(body);
        LiveAnswers.Lineups out = lineups(game);
        if (players.isEmpty()) {
            // none read from GOAL API's answer: what it said, the start of it (Settings › Debugging and the logs: to see
            // whether they weren't out yet or came in a shape this doesn't read)
            String said = JsonMaps.write(body);
            out = out.withAnswer(said.length() > 1500 ? said.substring(0, 1500) + "…" : said);
            log.info("GOAL API line-ups for game {}: none read from {}", game, out.answer());
        }
        return out;
    }


    /**
     * Each side's starting goalkeeper [home, away] for a followed game: from its saved line-ups (no call), else GOAL
     * API's (1 call), whose whole line-ups are kept for the Players card.
     */
    String[] keepersFor(String fixtureId) {
        Long game = games.game(GameRepository.GOAL, fixtureId).orElse(null);
        List<Map<String, Object>> saved = game == null ? List.of() : savedLineups(game);
        if (saved.isEmpty()) {
            return MatchTimeline.keepersOf(goal.lineups(fixtureId));     // saved by GoalSavers.Lineups
        }
        String[] gk = new String[2];
        for (Map<String, Object> p : saved) {
            int side = "home".equals(p.get("side")) ? 0 : 1;
            if (gk[side] == null && "start".equals(p.get("role"))
                    && String.valueOf(p.get("position")).toLowerCase(Locale.ROOT).startsWith("goalkeeper")) {
                gk[side] = JsonMaps.text(p.get("name"));
            }
        }
        return gk;
    }

    /** A game's saved line-ups, in GOAL API's order (home's first). */
    List<Map<String, Object>> savedLineups(long game) {
        return media.lineups(game);
    }

    /**
     * fetch: false: as saved only (no call); {checkedAt} when looked for before and none came. true: asks GOAL API
     * now (1 call, as asked on the match page), a finished game only.
     */
    LiveAnswers.Highlights highlights(String id, boolean fetch) {
        Long game = games.game(GameRepository.GOAL, id).orElse(null);
        Optional<MediaRepository.Video> saved = game == null ? Optional.empty() : media.video(game);
        if (saved.isPresent() && saved.get().url() != null && !saved.get().url().isBlank()) {
            return new LiveAnswers.Highlights(saved.get().url(), saved.get().title(), null);
        }
        LiveAnswers.Highlights out = new LiveAnswers.Highlights(null, null, saved.map(MediaRepository.Video::checkedAt).orElse(null));
        if (!fetch || !finished.test(id)) {
            return out;
        }
        String url = null, title = null;
        try {
            for (Map<String, Object> v : JsonMaps.maps(goal.highlights(id).get("data"))) {   // saved by GoalSavers.Highlights
                String u = JsonMaps.text(v.get("url"));
                if (u != null && u.startsWith("https://")) {
                    url = u;
                    title = JsonMaps.text(v.get("title"));
                    break;
                }
            }
        } catch (RuntimeException e) {
            log.warn("GOAL API video for {} failed: {}", id, Failures.forLog(e));
            return out;
        }
        return url != null ? new LiveAnswers.Highlights(url, title, null) : out;
    }
}
