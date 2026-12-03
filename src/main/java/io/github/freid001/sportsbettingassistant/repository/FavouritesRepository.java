package io.github.freid001.sportsbettingassistant.repository;

import java.util.List;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * The favourites table: favourite teams by our team id, or by name (a nation with no saved team, or one saved before
 * favourites had ids). Its calls are traced by name, e.g. {@code FavouritesRepository.all (0.3 ms)}.
 */
@Repository
public class FavouritesRepository {

    /** A favourite as the pages show it: the team's names and crest (or just the name it's kept by). */
    public record Favourite(Long teamId, String type, String name, String shortName, String tla, String crest) {
    }

    /** One to save: by team id, or by name. */
    public record NewFavourite(Long teamId, String name, String type) {
    }

    /** A favourite kept by name, and its place in the list. */
    public record ByName(int position, String name) {
    }

    /** A saved team's names (to match a favourite kept by name). */
    public record TeamName(long id, String name, String shortName) {
    }

    private final JdbcClient db;

    public FavouritesRepository(JdbcClient db) {
        this.db = db;
    }

    /** In their order, with each team's names and crest. */
    public List<Favourite> all() {
        return db.sql("SELECT f.team_id, f.type, COALESCE(t.name, f.name) AS name, COALESCE(t.short_name, f.name) AS short_name, "
                        + "t.tla, t.crest FROM favourites f LEFT JOIN teams t ON t.id = f.team_id ORDER BY f.position")
                .query((rs, i) -> new Favourite(rs.getObject("team_id") == null ? null : rs.getLong("team_id"), rs.getString("type"),
                        rs.getString("name"), rs.getString("short_name"), rs.getString("tla"), rs.getString("crest")))
                .list();
    }

    /** Replaces them all, in this order (run it in a transaction). */
    public void replaceAll(List<NewFavourite> favourites) {
        db.sql("DELETE FROM favourites").update();
        int position = 0;
        for (NewFavourite f : favourites) {
            db.sql("INSERT OR IGNORE INTO favourites (position, team_id, name, type) VALUES (?, ?, ?, ?)")
                    .params(position++, f.teamId(), f.name(), f.type()).update();
        }
    }

    public boolean teamExists(long teamId) {
        return db.sql("SELECT 1 FROM teams WHERE id = ?").param(teamId).query(Integer.class).optional().isPresent();
    }

    public boolean isFavourite(long teamId) {
        return db.sql("SELECT 1 FROM favourites WHERE team_id = ?").param(teamId).query(Integer.class).optional().isPresent();
    }

    /** The favourites kept by name. */
    public List<ByName> byName() {
        return db.sql("SELECT position, name FROM favourites WHERE team_id IS NULL")
                .query((rs, i) -> new ByName(rs.getInt(1), rs.getString(2))).list();
    }

    /** Every saved team's names. */
    public List<TeamName> teamNames() {
        return db.sql("SELECT id, name, short_name FROM teams").query((rs, i) -> new TeamName(rs.getLong(1), rs.getString(2), rs.getString(3)))
                .list();
    }

    /** A favourite kept by name is this team: kept by its id from now on. */
    public void link(int position, long teamId) {
        db.sql("UPDATE favourites SET team_id = ?, name = NULL WHERE position = ?").params(teamId, position).update();
    }
}
