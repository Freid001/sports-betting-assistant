package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.clockworkcastle.steward.StewardEndpoints.Args;
import io.github.clockworkcastle.steward.endpoint.Saver;
import org.springframework.beans.factory.ObjectFactory;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.MediaRepository;
import io.github.freid001.sportsbettingassistant.service.LiveService;

/**
 * Where every GoalEndpoints answer goes (@SaveWith), and for the on-demand ones whether what they found is still there:
 * Steward saves an answer with its fetch, and calls a saver's {@code has} before its other rules, so line-ups and
 * highlights stay due until they're found (an answer with nothing yet is noted as looked for, nothing more).
 */
public final class GoalSavers {

    private GoalSavers() {
    }

    // ---- Refresh Matches' and History's calls: each answer into the football tables (GoalStats), by competition or team

    /** A competition's teams (our code: "PL"). */
    public record Teams(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveTeams(args.text("league"), response); }
    }

    /** A competition's next 30 days of fixtures. */
    public record Fixtures(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveFixtures(args.text("league"), response); }
    }

    /** A page of this season's results. */
    public record Results(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) {
            stats.saveResultsPage(args.text("league"), args.number("page").intValue(), response);
        }
    }

    /** A competition's table. */
    public record Table(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveStandings(args.text("league"), response); }
    }

    /** A competition's top scorers. */
    public record Scorers(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveScorers(args.text("league"), response); }
    }

    /** A team's players and their season so far (our team id). */
    public record Squad(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveSquad(args.number("team"), response); }
    }

    /** A page of a competition's history (last season's results). */
    public record History(GoalStats stats) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) {
            stats.saveHistoryPage(args.text("league"), args.number("page").intValue(), response);
        }
    }

    /** The two teams' previous meetings, by our fixture id (kept a week: GoalEndpoints.headToHead's @Stale). */
    public record HeadToHead(GoalStats stats, FootballRepository tables) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { stats.saveHeadToHead(args.number("game"), response); }

        @Override
        public boolean has(Args args) { return tables.headToHeadSavedAt(args.number("game")).isPresent(); }
    }

    /** A game's line-ups, by GOAL API's fixture id: kept once announced; before then, only when they were looked for. */
    public record Lineups(MediaRepository media, GameRepository games) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) {
            List<Map<String, Object>> players = MatchTimeline.lineupsOf(response);
            games.game(GameRepository.GOAL, args.text("fixture")).ifPresent(g -> media.saveLineups(g, players, Instant.now().toString()));
        }

        @Override
        public boolean has(Args args) {
            return games.game(GameRepository.GOAL, args.text("fixture")).map(g -> !media.lineups(g).isEmpty()).orElse(false);
        }
    }

    /** A finished game's highlights video, by GOAL API's fixture id: the first https link, else noted as looked for. */
    public record Highlights(MediaRepository media, GameRepository games) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) {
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
            games.game(GameRepository.GOAL, args.text("fixture")).ifPresent(g -> media.saveVideo(g, found, named, Instant.now().toString()));
        }

        @Override
        public boolean has(Args args) {
            Optional<Long> game = games.game(GameRepository.GOAL, args.text("fixture"));
            return game.flatMap(media::video).map(v -> v.url() != null && !v.url().isBlank()).orElse(false);
        }
    }

    /**
     * A Live Stats answer (GoalEndpoints' live calls): handed back to Live Stats, which keeps it as it does today
     * (LiveCalls). Live Stats is looked up when an answer comes, not when Steward registers its endpoints: it needs them.
     */
    public record Live(ObjectFactory<LiveService> live) implements Saver<Map<String, Object>, Args> {
        public void save(Map<String, Object> response, Args args) { live.getObject().answered(response); }
    }
}
