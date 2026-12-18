package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.clockworkcastle.steward.endpoint.Saver;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;

/**
 * Where GoalEndpoints' on-demand calls' answers go (@SaveWith), and whether what they found is still there: Steward
 * saves an answer with its fetch, and calls a saver's {@code has} before its other rules, so line-ups and highlights
 * stay due until they're found (an answer with nothing yet is noted as looked for, nothing more).
 */
public final class GoalSavers {

    private GoalSavers() {
    }

    /** The two teams' previous meetings, by our fixture id (kept a week: GoalEndpoints.headToHead's @StaleAfter). */
    public record HeadToHead(GoalStats stats, FootballRepository tables) implements Saver<Map<String, Object>, HeadToHead.Game> {
        public record Game(long game) {
        }

        public void save(Map<String, Object> response, Game call) { stats.saveHeadToHead(call.game(), response); }

        @Override
        public boolean has(Game call) { return tables.headToHeadSavedAt(call.game()).isPresent(); }
    }

    /** A game's line-ups, by GOAL API's fixture id: kept once announced; before then, only when they were looked for. */
    public record Lineups(MediaRepository media, GameRepository games) implements Saver<Map<String, Object>, Lineups.Fixture> {
        public record Fixture(String fixture) {
        }

        public void save(Map<String, Object> response, Fixture call) {
            List<Map<String, Object>> players = MatchTimeline.lineupsOf(response);
            games.game(GameRepository.GOAL, call.fixture()).ifPresent(g -> media.saveLineups(g, players, Instant.now().toString()));
        }

        @Override
        public boolean has(Fixture call) {
            return games.game(GameRepository.GOAL, call.fixture()).map(g -> !media.lineups(g).isEmpty()).orElse(false);
        }
    }

    /** A finished game's highlights video, by GOAL API's fixture id: the first https link, else noted as looked for. */
    public record Highlights(MediaRepository media, GameRepository games) implements Saver<Map<String, Object>, Highlights.Fixture> {
        public record Fixture(String fixture) {
        }

        public void save(Map<String, Object> response, Fixture call) {
            String url = null, title = null;
            for (Map<String, Object> v : JsonMaps.maps(response.get("data"))) {
                String u = JsonMaps.text(v.get("url"));
                if (u != null && u.startsWith("https://")) {
                    url = u;
                    title = JsonMaps.text(v.get("title"));
                    break;
                }
            }
            String found = url, named = title;
            games.game(GameRepository.GOAL, call.fixture()).ifPresent(g -> media.saveVideo(g, found, named, Instant.now().toString()));
        }

        @Override
        public boolean has(Fixture call) {
            Optional<Long> game = games.game(GameRepository.GOAL, call.fixture());
            return game.flatMap(media::video).map(v -> v.url() != null && !v.url().isBlank()).orElse(false);
        }
    }
}
