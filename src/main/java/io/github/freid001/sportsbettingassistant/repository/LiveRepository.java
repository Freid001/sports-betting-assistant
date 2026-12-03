package io.github.freid001.sportsbettingassistant.repository;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.stereotype.Repository;

import io.github.clockworkcastle.quartermaster.json.Json;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.service.LiveService;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;

/**
 * Live Stats' tables: the followed games' state (live_state), their stats at each point (live_points,
 * live_point_stats, live_shooters), the Timeline (live_events), the commentary (live_commentary, and when it was last
 * read), and the games to follow (live_follow). LiveService keeps them in memory and saves them all here after each
 * change; read back after a restart. Traced by name, e.g. {@code LiveRepository.saveState}.
 */
@Repository
public class LiveRepository {

    private static final ZoneId UK = ZoneId.of("Europe/London");
    private final Store store;

    public LiveRepository(Store store) {
        this.store = store;
    }

    // ---------------------------------------------------------------- saving (in one transaction: LiveService.save)

    /** Empties the live tables (all of it is saved again after). */
    public void clear() {
        for (String table : new String[] {"live_events", "live_point_stats", "live_points", "live_shooters",
                "live_commentary", "live_commentary_reads", "live_state"}) {
            store.update("DELETE FROM " + table);
        }
    }

    /** A followed game's state; ticked: its place among the ticked games (from 1), or null. */
    public void saveState(long game, Map<String, Object> f, Integer ticked) {
        store.update("INSERT OR REPLACE INTO live_state (game_id, league_id, status, live, minute, elapsed, extra, "
                + "period, home_score, away_score, ht_home, ht_away, updated_at, ticked) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                game, GoalData.text(f, "leagueId"), GoalData.text(f, "status"), Json.yes(f.get("live")),
                GoalData.text(f, "minute"), whole(f.get("elapsed")), whole(f.get("extra")), GoalData.text(f, "period"),
                whole(f.get("homeScore")), whole(f.get("awayScore")), whole(f.get("htHome")), whole(f.get("htAway")),
                GoalData.text(f, "updatedAt"), ticked);
    }

    /** A player with shots in a game (side: home or away), in order. */
    public void saveShooter(long game, String side, int position, Map<String, Object> pl) {
        store.update("INSERT INTO live_shooters (game_id, side, position, name, shots, on_target, goals) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)", game, side, position, GoalData.text(pl, "name"),
                pl.get("shots"), pl.get("onTarget"), pl.get("goals"));
    }

    /** One point's numbers (LIVE: the latest) and its stat rows: numbers as numbers, "56%" as 56 with its unit. */
    public void savePoint(long game, String point, String minute, Long homeScore, Long awayScore, Object xg, Boolean fin,
                          String savedAt, Object rows) {
        List<?> x = xg instanceof List<?> l && l.size() == 2 ? l : null;
        store.update("INSERT OR REPLACE INTO live_points (game_id, point, minute, home_score, away_score, xg_home, xg_away, "
                + "final, saved_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)", game, point, minute, homeScore, awayScore,
                x == null ? null : x.get(0), x == null ? null : x.get(1), fin, savedAt);
        int position = 0;
        for (Map<String, Object> r : Json.maps(rows)) {
            String home = GoalData.text(r, "home"), away = GoalData.text(r, "away");
            store.update("INSERT INTO live_point_stats (game_id, point, position, stat, home, away, unit) VALUES (?, ?, ?, ?, ?, ?, ?)",
                    game, point, position++, GoalData.text(r, "label"), LiveService.statNumber(home), LiveService.statNumber(away),
                    home != null && home.contains("%") ? "%" : null);
        }
    }

    /** One Timeline event of a game, in order (seq). */
    public void saveEvent(long game, int seq, Map<String, Object> e) {
        store.update("INSERT INTO live_events (game_id, seq, kind, side, player, assist, info, score, minute, "
                + "half, elapsed, sort_order, source, seen_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                game, seq, GoalData.text(e, "kind"), GoalData.text(e, "side"), GoalData.text(e, "player"),
                GoalData.text(e, "assist"), GoalData.text(e, "info"), GoalData.text(e, "score"), GoalData.text(e, "minute"),
                e.get("half"), e.get("elapsed"), e.get("order"), GoalData.text(e, "source"), GoalData.text(e, "at"));
    }

    /** One line of a game's commentary, in order (seq). */
    public void saveCommentaryLine(long game, int seq, Map<String, Object> l) {
        store.update("INSERT INTO live_commentary (game_id, seq, clock, half, minute, sort_order, side, player, "
                + "kind, text) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                game, seq, GoalData.text(l, "clock"), l.get("half"), GoalData.text(l, "minute"), l.get("sec"),
                GoalData.text(l, "side"), GoalData.text(l, "player"), GoalData.text(l, "kind"), GoalData.text(l, "text"));
    }

    /** When a game's commentary was last read. */
    public void saveCommentaryRead(long game, Instant read) {
        store.update("INSERT INTO live_commentary_reads (game_id, read_at) VALUES (?, ?)", game, read.toString());
    }

    /** The games to follow (picked with the match page's play button). */
    public void replaceFollowing(Collection<Long> games) {
        store.update("DELETE FROM live_follow");
        for (Long game : games) {
            store.update("INSERT OR REPLACE INTO live_follow (game_id) VALUES (?)", game);
        }
    }

    /** A finished game's final score (and half-time, if known) onto the game itself. */
    public void finished(long game, Long home, Long away, Long htHome, Long htAway) {
        store.update("UPDATE games SET status = 'FINISHED', home_goals = ?, "
                + "away_goals = ?, ht_home = COALESCE(?, ht_home), ht_away = COALESCE(?, ht_away) WHERE id = ?",
                home, away, htHome, htAway, game);
    }

    /** Forgets when something last finished (e.g. "live": never refreshed). */
    public void forgetRefresh(String name) {
        store.update("DELETE FROM refreshes WHERE name = ?", name);
    }

    // ---------------------------------------------------------------- reading

    /** A game's competition, kick-off, and teams' short names: {competition, kickoffAt, home, away}. */
    public Optional<String[]> game(long game) {
        return store.first("SELECT g.competition, g.kickoff_at, COALESCE(h.short_name, h.name), COALESCE(a.short_name, a.name) "
                + "FROM games g JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id WHERE g.id = ?",
                rs -> new String[] {rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4)}, game);
    }

    /** Our team for GOAL API's id for it. */
    public Optional<Long> teamByGoalId(String goalId) {
        return store.first("SELECT team_id FROM goal_teams WHERE goal_id = ?", rs -> rs.getLong(1), goalId);
    }

    /** A team's short name, else its name. */
    public Optional<String> teamName(long teamId) {
        return store.first("SELECT COALESCE(short_name, name) FROM teams WHERE id = ?", rs -> rs.getString(1), teamId);
    }

    /** The followed games' state, as LiveService keeps it (with gameId and ticked), by kick-off. */
    public List<Map<String, Object>> states() {
        return store.query("SELECT s.*, x.source_id AS fixture_id, g.competition, g.kickoff_at, "
                + "COALESCE(h.short_name, h.name) AS home, COALESCE(a.short_name, a.name) AS away FROM live_state s "
                + "JOIN games g ON g.id = s.game_id JOIN game_sources x ON x.game_id = s.game_id AND x.source = 'goal' "
                + "JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id ORDER BY g.kickoff_at", rs -> {
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("gameId", rs.getLong("game_id"));
            g.put("id", rs.getString("fixture_id"));
            g.put("tournament", Competitions.tournament(rs.getString("competition")));
            g.put("leagueId", rs.getString("league_id"));
            Instant ko = GoalData.instant(rs.getString("kickoff_at"));
            g.put("date", ko == null ? null : LocalDate.ofInstant(ko, UK).toString());
            g.put("kickoff", rs.getString("kickoff_at"));
            g.put("home", rs.getString("home"));
            g.put("away", rs.getString("away"));
            g.put("homeScore", text(Store.longOrNull(rs, "home_score")));
            g.put("awayScore", text(Store.longOrNull(rs, "away_score")));
            g.put("status", rs.getString("status"));
            g.put("live", rs.getInt("live") == 1);
            g.put("minute", rs.getString("minute"));
            g.put("elapsed", text(Store.longOrNull(rs, "elapsed")));
            g.put("extra", text(Store.longOrNull(rs, "extra")));
            g.put("period", rs.getString("period"));
            g.put("htHome", text(Store.longOrNull(rs, "ht_home")));
            g.put("htAway", text(Store.longOrNull(rs, "ht_away")));
            g.put("updatedAt", rs.getString("updated_at"));
            g.put("ticked", Store.longOrNull(rs, "ticked"));
            return g;
        });
    }

    /** Every saved point (LIVE and 30, HT, 60, 80, FT) of every game: {game, point, xg, minute, homeScore, ...}. */
    public List<Map<String, Object>> points() {
        return store.query("SELECT * FROM live_points ORDER BY game_id", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("point", rs.getString("point"));
            Double h = Store.doubleOrNull(rs, "xg_home"), a = Store.doubleOrNull(rs, "xg_away");
            if (h != null && a != null) {
                m.put("xg", List.of(h, a));
            }
            m.put("minute", rs.getString("minute"));
            m.put("homeScore", text(Store.longOrNull(rs, "home_score")));
            m.put("awayScore", text(Store.longOrNull(rs, "away_score")));
            m.put("final", rs.getInt("final") == 1);
            m.put("savedAt", rs.getString("saved_at"));
            return m;
        });
    }

    /** A point's stat rows, as the pages show them ("56%"). */
    public List<Map<String, Object>> pointStats(long game, String point) {
        return store.query("SELECT stat, home, away, unit FROM live_point_stats "
                + "WHERE game_id = ? AND point = ? ORDER BY position", rs -> GoalData.row(rs.getString(1),
                        LiveService.statText(rs.getString(1), Store.doubleOrNull(rs, "home"), rs.getString(4)),
                        LiveService.statText(rs.getString(1), Store.doubleOrNull(rs, "away"), rs.getString(4))), game, point);
    }

    /** A side's players with shots: {name, shots, onTarget, goals}. */
    public List<Map<String, Object>> shooters(long game, String side) {
        return store.query("SELECT * FROM live_shooters WHERE game_id = ? AND side = ? ORDER BY position", rs -> {
            Map<String, Object> pl = new LinkedHashMap<>();
            pl.put("name", rs.getString("name"));
            pl.put("shots", rs.getInt("shots"));
            pl.put("onTarget", rs.getInt("on_target"));
            pl.put("goals", rs.getInt("goals"));
            return pl;
        }, game, side);
    }

    /** Every game's Timeline events, in order, each with its game. */
    public List<Map<String, Object>> events() {
        return store.query("SELECT * FROM live_events ORDER BY game_id, seq", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("kind", rs.getString("kind"));
            m.put("side", rs.getString("side"));
            m.put("player", rs.getString("player"));
            m.put("assist", rs.getString("assist"));
            m.put("info", rs.getString("info"));
            m.put("source", rs.getString("source"));
            m.put("score", rs.getString("score"));
            m.put("minute", rs.getString("minute"));
            m.put("half", rs.getInt("half"));
            m.put("elapsed", rs.getInt("elapsed"));
            m.put("order", rs.getInt("sort_order"));
            m.put("at", rs.getString("seen_at"));
            return m;
        });
    }

    /** Every game's commentary lines, in order, each with its game. */
    public List<Map<String, Object>> commentary() {
        return store.query("SELECT * FROM live_commentary ORDER BY game_id, seq", rs -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("game", rs.getLong("game_id"));
            m.put("clock", rs.getString("clock"));
            m.put("half", rs.getInt("half"));
            m.put("minute", rs.getString("minute"));
            m.put("sec", rs.getInt("sort_order"));
            m.put("side", rs.getString("side"));
            m.put("player", rs.getString("player"));
            m.put("kind", rs.getString("kind"));
            m.put("text", rs.getString("text"));
            return m;
        });
    }

    /** When each game's commentary was last read: game id → time. */
    public Map<Long, Instant> commentaryReads() {
        Map<Long, Instant> out = new LinkedHashMap<>();
        store.query("SELECT game_id, read_at FROM live_commentary_reads", rs -> {
            Instant at = GoalData.instant(rs.getString("read_at"));
            if (at != null) {
                out.put(rs.getLong("game_id"), at);
            }
            return null;
        });
        return out;
    }

    /** The games to follow, by kick-off. */
    public List<Long> following() {
        return store.query("SELECT f.game_id FROM live_follow f JOIN games g ON g.id = f.game_id ORDER BY g.kickoff_at",
                rs -> rs.getLong(1));
    }

    private static String text(Long n) {
        return n == null ? null : String.valueOf(n);
    }

    private static Long whole(Object o) {
        return LiveService.whole(o);
    }
}
