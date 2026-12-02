package io.github.freid001.sportsbettingassistant.football.live;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * A game's line-ups (game_lineups, and when GOAL API was last asked: game_lineup_reads) and its highlights video
 * (game_videos). Traced by name, e.g. {@code MediaRepository.lineups (0.2 ms)}.
 */
@Repository
public class MediaRepository {

    /** A game's highlights video as saved: url null or blank: none came when last checked. */
    public record Video(String url, String title, String checkedAt) {
    }

    private final JdbcClient db;

    public MediaRepository(JdbcClient db) {
        this.db = db;
    }

    /** A game's line-ups, in GOAL API's order (home's first): {side, role, name, number, position}. */
    public List<Map<String, Object>> lineups(long game) {
        return db.sql("SELECT side, role, name, number, position FROM game_lineups WHERE game_id = ? ORDER BY seq").param(game)
                .query((rs, i) -> {
                    Map<String, Object> p = new LinkedHashMap<>();
                    p.put("side", rs.getString(1));
                    p.put("role", rs.getString(2));
                    p.put("name", rs.getString(3));
                    p.put("number", rs.getString(4));
                    p.put("position", rs.getString(5));
                    return p;
                }).list();
    }

    /** When GOAL API was last asked for a game's line-ups. */
    public Optional<String> lineupsCheckedAt(long game) {
        return db.sql("SELECT checked_at FROM game_lineup_reads WHERE game_id = ?").param(game).query(String.class).optional();
    }

    /** Records that a game's line-ups were looked for, and keeps them if any came (run it in a transaction). */
    public void saveLineups(long game, List<Map<String, Object>> players, String checkedAt) {
        db.sql("INSERT OR REPLACE INTO game_lineup_reads (game_id, checked_at) VALUES (?, ?)").params(game, checkedAt).update();
        if (players.isEmpty()) {
            return;
        }
        db.sql("DELETE FROM game_lineups WHERE game_id = ?").param(game).update();
        for (int i = 0; i < players.size(); i++) {
            Map<String, Object> p = players.get(i);
            db.sql("INSERT INTO game_lineups (game_id, seq, side, role, name, number, position) VALUES (?, ?, ?, ?, ?, ?, ?)")
                    .params(game, i, p.get("side"), p.get("role"), p.get("name"), p.get("number"), p.get("position")).update();
        }
    }

    public Optional<Video> video(long game) {
        return db.sql("SELECT url, title, checked_at FROM game_videos WHERE game_id = ?").param(game)
                .query((rs, i) -> new Video(rs.getString(1), rs.getString(2), rs.getString(3))).optional();
    }

    public void saveVideo(long game, String url, String title, String checkedAt) {
        db.sql("INSERT OR REPLACE INTO game_videos (game_id, url, title, checked_at) VALUES (?, ?, ?, ?)")
                .params(game, url, title, checkedAt).update();
    }
}
