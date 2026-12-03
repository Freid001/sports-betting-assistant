package io.github.freid001.sportsbettingassistant.repository;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.clockworkcastle.quartermaster.json.Json;
import io.github.clockworkcastle.quartermaster.repository.Store;

/**
 * The saved odds (The Odds API): matches (odds_events), their prices (odds_prices, bookmakers), each Refresh Odds
 * (odds_fetches and what it asked for), the extra markets fetched per match (odds_extra_fetches), and the in-play
 * prices at each bet window (odds_live_points, odds_live_prices). OddsCacheService fetches; this keeps and reads.
 * Traced by name, e.g. {@code OddsRepository.events (2.1 ms)}.
 */
@Repository
public class OddsRepository {

    /** A game in a competition, as the Football page lists it (with The Odds API's id for it, if linked). */
    public record Game(long id, String kickoffAt, long homeTeamId, long awayTeamId, String home, String away, String status,
                       Object homeGoals, Object awayGoals, String oddsId) {
    }

    private final Store store;
    private final JdbcClient db;   // the SQL (Sql: values stored as before)

    public OddsRepository(Store store) {
        this.store = store;
        this.db = JdbcClient.create(store.dataSource());
    }

    // ---------------------------------------------------------------- matches and Refresh Odds

    /** Saves (or updates) a match as The Odds API lists it. */
    public void saveEvent(String id, String sport, Map<String, Object> e) {
        db.sql("INSERT INTO odds_events (id, sport, sport_title, kickoff_at, home_team, away_team) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET sport = excluded.sport, sport_title = excluded.sport_title, "
                + "kickoff_at = excluded.kickoff_at, home_team = excluded.home_team, away_team = excluded.away_team").params(Sql.values(id, sport, Json.text(e.get("sport_title")), Json.text(e.get("commence_time")),
                Json.text(e.get("home_team")), Json.text(e.get("away_team")))).update();
    }

    /** A sport's matches. */
    public List<String> eventIds(String sport) {
        return db.sql("SELECT id FROM odds_events WHERE sport = ?").params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    /** A sport's matches with no prices saved (listed only). */
    public List<String> unpricedEvents(String sport) {
        return db.sql("SELECT id FROM odds_events e WHERE sport = ? AND NOT EXISTS "
                + "(SELECT 1 FROM odds_prices p WHERE p.event_id = e.id)").params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    /** A sport's matches kicking off between two times (ISO-8601), by kick-off. */
    public List<String> eventIdsBetween(String sport, String from, String to) {
        return db.sql("SELECT id FROM odds_events WHERE sport = ? AND kickoff_at >= ? AND kickoff_at <= ? ORDER BY kickoff_at").params(Sql.values(sport, from, to)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    /** The sport a match is in. */
    public Optional<String> sportOf(String eventId) {
        return Sql.first(db.sql("SELECT sport FROM odds_events WHERE id = ?").params(Sql.values(eventId)).query(Sql.map(rs -> rs.getString(1))).list());
    }

    public int eventCount(String sport) {
        return Sql.first(db.sql("SELECT COUNT(*) FROM odds_events WHERE sport = ?").params(Sql.values(sport)).query(Sql.map(rs -> rs.getInt(1))).list()).orElse(0);
    }

    /** Sports (keys like this, e.g. "soccer_%") with a Refresh Odds or listed matches. */
    public List<String> sportsLike(String pattern) {
        return db.sql("SELECT sport FROM odds_fetches WHERE sport LIKE ? UNION SELECT DISTINCT sport FROM odds_events "
                + "WHERE sport LIKE ? ORDER BY sport").params(Sql.values(pattern, pattern)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    /** A Refresh Odds of a sport: when, for how many days ahead, and its cost. */
    public void saveFetch(String sport, String fetchedAt, int days, Integer credits) {
        db.sql("INSERT OR REPLACE INTO odds_fetches (sport, fetched_at, days, credits) VALUES (?, ?, ?, ?)").params(Sql.values(sport, fetchedAt, days, credits)).update();
    }

    /** A match's extra markets fetched from a bookmaker: when, the cost, and which came back. */
    public void saveExtraFetch(String eventId, String bookmaker, String fetchedAt, int credits, Collection<String> markets) {
        db.sql("INSERT OR REPLACE INTO odds_extra_fetches (event_id, bookmaker, fetched_at, credits) VALUES (?, ?, ?, ?)").params(Sql.values(eventId, bookmaker, fetchedAt, credits)).update();
        db.sql("DELETE FROM odds_extra_fetch_markets WHERE event_id = ? AND bookmaker = ?").params(Sql.values(eventId, bookmaker)).update();
        for (String m : markets) {
            db.sql("INSERT INTO odds_extra_fetch_markets (event_id, bookmaker, market) VALUES (?, ?, ?)").params(Sql.values(eventId, bookmaker, m)).update();
        }
    }

    // ---------------------------------------------------------------- the bookmaker picked (a setting of its own)

    public Optional<String> bookmaker() {
        return Sql.first(db.sql("SELECT value FROM settings WHERE name = 'bookmaker'").query(Sql.map(rs -> rs.getString(1))).list());
    }

    public void saveBookmaker(String key) {
        db.sql("INSERT OR REPLACE INTO settings (name, value) VALUES ('bookmaker', ?)").params(Sql.values(key)).update();
    }

    // ---------------------------------------------------------------- the Football page's games

    /** A competition's games kicking off between two times, with The Odds API's id for each, if linked. */
    public List<Game> games(String code, String from, String to) {
        return db.sql("SELECT g.id, g.kickoff_at, g.home_team_id, g.away_team_id, h.name AS home, a.name AS away, "
                + "g.status, g.home_goals, g.away_goals, "
                + "(SELECT s.source_id FROM game_sources s WHERE s.game_id = g.id AND s.source = 'odds' LIMIT 1) AS odds_id "
                + "FROM games g JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id "
                + "WHERE g.competition = ? AND g.kickoff_at >= ? AND g.kickoff_at <= ? ORDER BY g.kickoff_at, g.id").params(Sql.values(code, from, to)).query(Sql.map(rs -> new Game(rs.getLong("id"), rs.getString("kickoff_at"), rs.getLong("home_team_id"), rs.getLong("away_team_id"),
                        rs.getString("home"), rs.getString("away"), rs.getString("status"), rs.getObject("home_goals"),
                        rs.getObject("away_goals"), rs.getString("odds_id")))).list();
    }

    /** Whether a competition has games from this time on. */
    public boolean hasGames(String code, String from) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at >= ?").params(Sql.values(code, from)).query(Sql.map(rs -> 1)).list()).isPresent();
    }

    // ---------------------------------------------------------------- in-play prices at each bet window

    /** The in-play prices at a point in the match (replacing any saved): markets as The Odds API answered. */
    public void saveLivePoint(String eventId, String bookmaker, String point, String fetchedAt, int credits,
                              List<Map<String, Object>> markets) {
        db.sql("INSERT OR REPLACE INTO odds_live_points (event_id, bookmaker, point, fetched_at, credits) "
                + "VALUES (?, ?, ?, ?, ?)").params(Sql.values(eventId, bookmaker, point, fetchedAt, credits)).update();
        db.sql("DELETE FROM odds_live_prices WHERE event_id = ? AND bookmaker = ? AND point = ?").params(Sql.values(eventId, bookmaker, point)).update();
        int position = 0;
        for (Map<String, Object> m : markets) {
            for (Map<String, Object> o : Json.maps(m.get("outcomes"))) {
                db.sql("INSERT INTO odds_live_prices (event_id, bookmaker, point, position, market, outcome, "
                        + "description, line, price) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(eventId, bookmaker, point,
                        position++, m.get("key"), Json.text(o.get("name")), Json.text(o.get("description")),
                        o.get("point"), o.get("price"))).update();
            }
        }
    }

    /** The in-play prices saved for a match, by point: {"HT": {fetchedAt, credits, markets: [...]}, ...}. */
    public Map<String, Object> livePoints(String eventId, String bookmaker) {
        Map<String, Object> points = new LinkedHashMap<>();
        db.sql("SELECT * FROM odds_live_points WHERE event_id = ? AND bookmaker = ?").params(Sql.values(eventId, bookmaker)).query(Sql.map(rs -> {
            Map<String, Object> p = new LinkedHashMap<>();
            p.put("fetchedAt", rs.getString("fetched_at"));
            p.put("credits", rs.getInt("credits"));
            p.put("markets", new ArrayList<Map<String, Object>>());
            points.put(rs.getString("point"), p);
            return p;
        })).list();
        // the prices, as The Odds API answered: [{key, outcomes:[{name, price, point?, description?}]}] in its order
        db.sql("SELECT * FROM odds_live_prices WHERE event_id = ? AND bookmaker = ? ORDER BY point, position").params(Sql.values(eventId, bookmaker)).query(Sql.map(rs -> {
            @SuppressWarnings("unchecked")
            Map<String, Object> p = (Map<String, Object>) points.get(rs.getString("point"));
            if (p == null) {
                return null;
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> markets = (List<Map<String, Object>>) p.get("markets");
            String key = rs.getString("market");
            if (markets.isEmpty() || !key.equals(markets.get(markets.size() - 1).get("key"))) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("key", key);
                m.put("outcomes", new ArrayList<Map<String, Object>>());
                markets.add(m);
            }
            Map<String, Object> o = new LinkedHashMap<>();
            o.put("name", rs.getString("outcome"));
            o.put("price", Store.doubleOrNull(rs, "price"));
            Double line = Store.doubleOrNull(rs, "line");
            if (line != null) {
                o.put("point", line);
            }
            if (rs.getString("description") != null) {
                o.put("description", rs.getString("description"));
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> outcomes = (List<Map<String, Object>>) markets.get(markets.size() - 1).get("outcomes");
            outcomes.add(o);
            return null;
        })).list();
        return points;
    }

    // ---------------------------------------------------------------- prices, and a sport's saved odds (moved as they were)

    /**
     * Saves a match's prices: first removes the prices of the markets in {@code replace} (and of any market in the
     * answer), so other markets saved earlier stay. Returns the markets that came back.
     */
    public Set<String> savePrices(String eventId, List<Map<String, Object>> bookmakers, Set<String> replace,
                                             Set<String> books) {
        Set<String> returned = new TreeSet<>();
        bookmakers.forEach(b -> Json.maps(b.get("markets")).forEach(m -> {
            if (!Json.maps(m.get("outcomes")).isEmpty() && Json.text(m.get("key")) != null) {
                returned.add(Json.text(m.get("key")));
            }
        }));
        Set<String> remove = new TreeSet<>(replace);
        remove.addAll(returned);
        for (String market : remove) {
            for (String book : books) {
                db.sql("DELETE FROM odds_prices WHERE event_id = ? AND market = ? AND bookmaker = ?").params(Sql.values(eventId, market, book)).update();
            }
        }
        int position = Sql.first(db.sql("SELECT COALESCE(MAX(position) + 1, 0) FROM odds_prices WHERE event_id = ?").params(Sql.values(eventId)).query(Sql.map(rs -> rs.getInt(1))).list()).orElse(0);
        for (Map<String, Object> b : bookmakers) {
            if (Json.text(b.get("key")) != null) {   // its name, once
                db.sql("INSERT INTO bookmakers (key, title) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET "
                        + "title = COALESCE(excluded.title, title)").params(Sql.values(Json.text(b.get("key")), Json.text(b.get("title")))).update();
            }
            for (Map<String, Object> m : Json.maps(b.get("markets"))) {
                for (Map<String, Object> o : Json.maps(m.get("outcomes"))) {
                    db.sql("INSERT INTO odds_prices (event_id, position, bookmaker, market, "
                            + "outcome, description, line, price, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(eventId, position++, Json.text(b.get("key")), Json.text(m.get("key")),
                            Json.text(o.get("name")), Json.text(o.get("description")), decimal(o.get("point")),
                            decimal(o.get("price")), Json.text(m.get("last_update")))).update();
                }
            }
        }
        return returned;
    }

    /** A fetch's comma list (as The Odds API was asked) as rows. */
    public void saveList(String table, String column, String sport, String list) {
        db.sql("DELETE FROM " + table + " WHERE sport = ?").params(Sql.values(sport)).update();
        if (list == null) {
            return;
        }
        for (String v : new LinkedHashSet<>(List.of(list.split(",")))) {
            if (!v.isBlank()) {
                db.sql("INSERT INTO " + table + " (sport, " + column + ") VALUES (?, ?)").params(Sql.values(sport, v.trim())).update();
            }
        }
    }

    public void deleteEvent(String eventId) {
        db.sql("DELETE FROM odds_prices WHERE event_id = ?").params(Sql.values(eventId)).update();
        db.sql("DELETE FROM odds_extra_fetches WHERE event_id = ?").params(Sql.values(eventId)).update();
        db.sql("DELETE FROM odds_extra_fetch_markets WHERE event_id = ?").params(Sql.values(eventId)).update();
        // (its in-play prices are kept: a match leaves the list once it's started)
        db.sql("DELETE FROM odds_events WHERE id = ?").params(Sql.values(eventId)).update();
    }

    /** A sport's last Refresh Odds: {sport, fetchedAt, days, creditsUsed, markets, bookmakers}; empty if never. */
    public Optional<Map<String, Object>> header(String sport) {
        return Sql.first(db.sql("SELECT * FROM odds_fetches WHERE sport = ?").params(Sql.values(sport)).query(Sql.map(rs -> {
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("sport", rs.getString("sport"));
            out.put("fetchedAt", rs.getString("fetched_at"));
            out.put("days", Store.longOrNull(rs, "days"));
            Long credits = Store.longOrNull(rs, "credits");
            out.put("creditsUsed", credits == null ? null : String.valueOf(credits));
            return out;
        })).list()).map(out -> {
            // (the pages read these as the comma lists The Odds API was asked for)
            out.put("markets", String.join(",", db.sql("SELECT market FROM odds_fetch_markets WHERE sport = ? ORDER BY market").params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list()));
            out.put("bookmakers", String.join(",", db.sql("SELECT bookmaker FROM odds_fetch_bookmakers WHERE sport = ? "
                    + "ORDER BY bookmaker").params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list()));
            return out;
        });
    }

    /** A sport's saved matches with their prices, as The Odds API answered (with our game and its teams). */
    public List<Map<String, Object>> events(String sport) {
        Map<String, Map<String, Object>> events = new LinkedHashMap<>();
        for (Map<String, Object> e : db.sql("SELECT e.*, g.id AS game_id, g.home_team_id, g.away_team_id FROM odds_events e "
                + "LEFT JOIN game_sources s ON s.source = 'odds' AND s.source_id = e.id LEFT JOIN games g ON g.id = s.game_id "
                + "WHERE e.sport = ? ORDER BY e.kickoff_at, e.id").params(Sql.values(sport)).query(Sql.map(rs -> {
            Map<String, Object> ev = new LinkedHashMap<>();
            ev.put("id", rs.getString("id"));
            // our game and its teams (GOAL API's, as the stats tables have them): null if the names weren't matched
            ev.put("game_id", Store.longOrNull(rs, "game_id"));
            ev.put("home_team_id", Store.longOrNull(rs, "home_team_id"));
            ev.put("away_team_id", Store.longOrNull(rs, "away_team_id"));
            ev.put("sport_key", sport);
            ev.put("sport_title", rs.getString("sport_title"));
            ev.put("commence_time", rs.getString("kickoff_at"));
            ev.put("home_team", rs.getString("home_team"));
            ev.put("away_team", rs.getString("away_team"));
            ev.put("extras_fetched_at", new LinkedHashMap<String, String>());   // bookmaker -> when its extra markets were fetched
            ev.put("bookmakers", new ArrayList<Map<String, Object>>());
            return ev;
        })).list()) {
            events.put(String.valueOf(e.get("id")), e);
        }
        db.sql("SELECT x.event_id, x.bookmaker, x.fetched_at FROM odds_extra_fetches x JOIN odds_events e ON e.id = x.event_id "
                + "WHERE e.sport = ?").params(Sql.values(sport)).query(Sql.map(rs -> {
                    Map<String, Object> ev = events.get(rs.getString(1));
                    if (ev != null) {
                        @SuppressWarnings("unchecked")
                        Map<String, String> at = (Map<String, String>) ev.get("extras_fetched_at");
                        at.put(rs.getString(2), rs.getString(3));
                    }
                    return null;
                })).list();
        db.sql("SELECT p.*, b.title AS bookmaker_title FROM odds_prices p JOIN odds_events e ON e.id = p.event_id "
                + "LEFT JOIN bookmakers b ON b.key = p.bookmaker WHERE e.sport = ? "
                + "ORDER BY p.event_id, CASE WHEN p.market IN ('h2h', 'totals', 'spreads') THEN 0 ELSE 1 END, p.position").params(Sql.values(sport)).query(Sql.map(rs -> {
                    Map<String, Object> ev = events.get(rs.getString("event_id"));
                    if (ev == null) {
                        return null;
                    }
                    Map<String, Object> bookmaker = find(list(ev, "bookmakers"), rs.getString("bookmaker"), () -> {
                        Map<String, Object> b = new LinkedHashMap<>();
                        b.put("key", rs.getString("bookmaker"));
                        b.put("title", rs.getString("bookmaker_title"));
                        b.put("markets", new ArrayList<Map<String, Object>>());
                        return b;
                    });
                    Map<String, Object> market = find(list(bookmaker, "markets"), rs.getString("market"), () -> {
                        Map<String, Object> m = new LinkedHashMap<>();
                        m.put("key", rs.getString("market"));
                        m.put("last_update", rs.getString("updated_at"));
                        m.put("outcomes", new ArrayList<Map<String, Object>>());
                        return m;
                    });
                    Map<String, Object> o = new LinkedHashMap<>();
                    o.put("name", rs.getString("outcome"));
                    String description = rs.getString("description");
                    if (description != null) {
                        o.put("description", description);
                    }
                    o.put("price", Store.doubleOrNull(rs, "price"));
                    Double point = Store.doubleOrNull(rs, "line");
                    if (point != null) {
                        o.put("point", point == Math.rint(point) ? (Object) point.longValue() : point);
                    }
                    list(market, "outcomes").add(o);
                    return null;
                })).list();
        return new ArrayList<>(events.values());
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> list(Map<String, Object> m, String key) {
        return (List<Map<String, Object>>) m.get(key);
    }

    /** The entry with this key in a list, adding a new one (made by {@code create}) if missing. */
    private static Map<String, Object> find(List<Map<String, Object>> list, String key, SqlSupplier create)
            throws SQLException {
        for (Map<String, Object> m : list) {
            if (Objects.equals(m.get("key"), key)) {
                return m;
            }
        }
        Map<String, Object> m = create.get();
        list.add(m);
        return m;
    }

    private interface SqlSupplier {
        Map<String, Object> get() throws SQLException;
    }

    static Double decimal(Object o) {
        if (o instanceof Number n) {
            return n.doubleValue();
        }
        try {
            return o == null ? null : Double.parseDouble(String.valueOf(o));
        } catch (NumberFormatException e) {
            return null;
        }
    }

}
