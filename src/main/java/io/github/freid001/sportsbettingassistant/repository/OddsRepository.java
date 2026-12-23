package io.github.freid001.sportsbettingassistant.repository;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.odds.Bookmaker;
import io.github.freid001.sportsbettingassistant.model.odds.LivePoint;
import io.github.freid001.sportsbettingassistant.model.odds.Market;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.Price;

/**
 * The saved odds, in our records: matches (odds_events), their prices (odds_prices, bookmakers), each Refresh Odds
 * (odds_fetches and what it asked for), the extra markets fetched per match (odds_extra_fetches), and the in-play
 * prices at each bet window (odds_live_points, odds_live_prices). The odds services fetch; this keeps and reads.
 * Traced by name, e.g. {@code OddsRepository.events (2.1 ms)}.
 */
@Repository
public class OddsRepository {

    /** A game in a competition, as the Football page lists it (with the odds provider's id for it, if linked). */
    public record Game(long id, String kickoffAt, long homeTeamId, long awayTeamId, String home, String away, String status,
                       Object homeGoals, Object awayGoals, String oddsId) {
    }

    /** A saved match with its prices, our game and its teams (null if not matched), and when its extras were fetched. */
    public record SavedMatch(Match match, Long gameId, Long homeTeamId, Long awayTeamId, Map<String, String> extrasFetchedAt) {
    }

    /** A sport's last Refresh Odds: when, how many days ahead, its cost, and what it asked for (comma lists). */
    public record Fetch(String sport, String fetchedAt, Long days, String creditsUsed, String markets, String bookmakers) {

        /** A sport whose matches are listed but whose odds haven't been fetched yet. */
        public static Fetch none(String sport) {
            return new Fetch(sport, null, null, null, "", "");
        }
    }

    private final JdbcClient db;   // the SQL (Sql: values stored as before)

    public OddsRepository(Store store) {
        this.db = JdbcClient.create(store.dataSource());
    }

    // ---------------------------------------------------------------- matches and Refresh Odds

    /** Saves (or updates) a match. */
    public void saveEvent(Match m) {
        db.sql("INSERT INTO odds_events (id, sport, sport_title, kickoff_at, home_team, away_team) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET sport = excluded.sport, sport_title = excluded.sport_title, "
                + "kickoff_at = excluded.kickoff_at, home_team = excluded.home_team, away_team = excluded.away_team")
                .params(Sql.values(m.id(), m.sportKey(), m.competitionName(), m.kickoffAt(), m.homeName(), m.awayName()))
                .update();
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
        return db.sql("SELECT id FROM odds_events WHERE sport = ? AND kickoff_at >= ? AND kickoff_at <= ? ORDER BY kickoff_at")
                .params(Sql.values(sport, from, to)).query(Sql.map(rs -> rs.getString(1))).list();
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

    /** A competition's games kicking off between two times, with the odds provider's id for each, if linked. */
    public List<Game> games(String code, String from, String to) {
        return db.sql("SELECT g.id, g.kickoff_at, g.home_team_id, g.away_team_id, h.name AS home, a.name AS away, "
                + "g.status, g.home_goals, g.away_goals, "
                + "(SELECT s.source_id FROM game_sources s WHERE s.game_id = g.id AND s.source = 'odds' LIMIT 1) AS odds_id "
                + "FROM games g JOIN teams h ON h.id = g.home_team_id JOIN teams a ON a.id = g.away_team_id "
                + "WHERE g.competition = ? AND g.kickoff_at >= ? AND g.kickoff_at <= ? ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(code, from, to))
                .query(Sql.map(rs -> new Game(rs.getLong("id"), rs.getString("kickoff_at"), rs.getLong("home_team_id"),
                        rs.getLong("away_team_id"), rs.getString("home"), rs.getString("away"), rs.getString("status"),
                        rs.getObject("home_goals"), rs.getObject("away_goals"), rs.getString("odds_id")))).list();
    }

    /** Whether a competition has games from this time on. */
    public boolean hasGames(String code, String from) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at >= ?").params(Sql.values(code, from)).query(Sql.map(rs -> 1)).list()).isPresent();
    }

    // ---------------------------------------------------------------- in-play prices at each bet window

    /** The in-play prices at a point in the match (replacing any saved). */
    public void saveLivePoint(String eventId, String bookmaker, String point, String fetchedAt, int credits, List<Market> markets) {
        db.sql("INSERT OR REPLACE INTO odds_live_points (event_id, bookmaker, point, fetched_at, credits) "
                + "VALUES (?, ?, ?, ?, ?)").params(Sql.values(eventId, bookmaker, point, fetchedAt, credits)).update();
        db.sql("DELETE FROM odds_live_prices WHERE event_id = ? AND bookmaker = ? AND point = ?").params(Sql.values(eventId, bookmaker, point)).update();
        int position = 0;
        for (Market m : markets) {
            for (Price p : m.prices()) {
                db.sql("INSERT INTO odds_live_prices (event_id, bookmaker, point, position, market, outcome, "
                        + "description, line, price) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(eventId, bookmaker, point,
                        position++, m.key(), p.name(), p.description(), p.point(), p.price())).update();
            }
        }
    }

    /** The in-play prices saved for a match, by point ("30", "HT", "60", "80"), in the order they came. */
    public Map<String, LivePoint> livePoints(String eventId, String bookmaker) {
        Map<String, String[]> heads = new LinkedHashMap<>();
        db.sql("SELECT point, fetched_at, credits FROM odds_live_points WHERE event_id = ? AND bookmaker = ?")
                .params(Sql.values(eventId, bookmaker))
                .query(Sql.map(rs -> heads.put(rs.getString(1), new String[] {rs.getString(2), String.valueOf(rs.getInt(3))}))).list();
        Map<String, Map<String, List<Price>>> byPoint = new LinkedHashMap<>();
        db.sql("SELECT point, market, outcome, description, line, price FROM odds_live_prices WHERE event_id = ? AND bookmaker = ? "
                + "ORDER BY point, position").params(Sql.values(eventId, bookmaker)).query(Sql.map(rs -> {
                    Double price = Store.doubleOrNull(rs, "price");
                    if (heads.containsKey(rs.getString("point")) && Price.valid(price)) {
                        byPoint.computeIfAbsent(rs.getString("point"), k -> new LinkedHashMap<>())
                                .computeIfAbsent(rs.getString("market"), k -> new ArrayList<>())
                                .add(new Price(rs.getString("outcome"), rs.getString("description"), Store.doubleOrNull(rs, "line"), price));
                    }
                    return null;
                })).list();
        Map<String, LivePoint> out = new LinkedHashMap<>();
        heads.forEach((point, head) -> {
            List<Market> markets = new ArrayList<>();
            byPoint.getOrDefault(point, Map.of()).forEach((key, prices) -> markets.add(new Market(key, null, prices)));
            out.put(point, new LivePoint(head[0], Integer.parseInt(head[1]), markets));
        });
        return out;
    }

    // ---------------------------------------------------------------- prices, and a sport's saved odds

    /** The markets that came back with prices. */
    public static Set<String> pricedMarkets(List<Bookmaker> bookmakers) {
        Set<String> returned = new TreeSet<>();
        bookmakers.forEach(b -> b.markets().stream().filter(m -> !m.prices().isEmpty()).forEach(m -> returned.add(m.key())));
        return returned;
    }

    /**
     * Saves a match's prices: first removes the prices of the markets in {@code replace} (and of any market in the
     * answer) for the bookmakers in {@code books}, so other markets and bookmakers saved earlier stay. Returns the
     * markets that came back with prices.
     */
    public Set<String> savePrices(String eventId, List<Bookmaker> bookmakers, Set<String> replace, Set<String> books) {
        Set<String> returned = pricedMarkets(bookmakers);
        Set<String> remove = new TreeSet<>(replace);
        remove.addAll(returned);
        for (String market : remove) {
            for (String book : books) {
                db.sql("DELETE FROM odds_prices WHERE event_id = ? AND market = ? AND bookmaker = ?").params(Sql.values(eventId, market, book)).update();
            }
        }
        int position = Sql.first(db.sql("SELECT COALESCE(MAX(position) + 1, 0) FROM odds_prices WHERE event_id = ?")
                .params(Sql.values(eventId)).query(Sql.map(rs -> rs.getInt(1))).list()).orElse(0);
        for (Bookmaker b : bookmakers) {
            db.sql("INSERT INTO bookmakers (key, title) VALUES (?, ?) ON CONFLICT(key) DO UPDATE SET "
                    + "title = COALESCE(excluded.title, title)").params(Sql.values(b.key(), b.title())).update();   // its name, once
            for (Market m : b.markets()) {
                for (Price p : m.prices()) {
                    db.sql("INSERT INTO odds_prices (event_id, position, bookmaker, market, "
                            + "outcome, description, line, price, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")
                            .params(Sql.values(eventId, position++, b.key(), m.key(), p.name(), p.description(), p.point(),
                                    p.price(), m.updatedAt())).update();
                }
            }
        }
        return returned;
    }

    /** A fetch's comma list (as the provider was asked) as rows. */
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

    /** A sport's last Refresh Odds; empty if never. */
    public Optional<Fetch> header(String sport) {
        return Sql.first(db.sql("SELECT sport, fetched_at, days, credits FROM odds_fetches WHERE sport = ?").params(Sql.values(sport))
                .query(Sql.map(rs -> {
                    Long credits = Store.longOrNull(rs, "credits");
                    return new String[] {rs.getString("sport"), rs.getString("fetched_at"),
                            String.valueOf(Store.longOrNull(rs, "days")), credits == null ? null : String.valueOf(credits)};
                })).list())
                .map(r -> new Fetch(r[0], r[1], "null".equals(r[2]) ? null : Long.valueOf(r[2]), r[3],
                        String.join(",", db.sql("SELECT market FROM odds_fetch_markets WHERE sport = ? ORDER BY market")
                                .params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list()),
                        String.join(",", db.sql("SELECT bookmaker FROM odds_fetch_bookmakers WHERE sport = ? ORDER BY bookmaker")
                                .params(Sql.values(sport)).query(Sql.map(rs -> rs.getString(1))).list())));
    }

    /**
     * A sport's saved matches with their prices (the match result, totals and spreads first, then the rest in the
     * order they came), with our game and its teams.
     */
    public List<SavedMatch> events(String sport) {
        record Row(String id, String title, String kickoff, String home, String away, Long gameId, Long homeId, Long awayId) {
        }
        List<Row> rows = db.sql("SELECT e.id, e.sport_title AS competition_name, e.kickoff_at, e.home_team AS home_name, "
                + "e.away_team AS away_name, g.id AS game_id, g.home_team_id, g.away_team_id FROM odds_events e "
                + "LEFT JOIN game_sources s ON s.source = 'odds' AND s.source_id = e.id LEFT JOIN games g ON g.id = s.game_id "
                + "WHERE e.sport = ? ORDER BY e.kickoff_at, e.id").params(Sql.values(sport))
                .query(Sql.map(rs -> new Row(rs.getString("id"), rs.getString("competition_name"), rs.getString("kickoff_at"),
                        rs.getString("home_name"), rs.getString("away_name"), Store.longOrNull(rs, "game_id"),
                        Store.longOrNull(rs, "home_team_id"), Store.longOrNull(rs, "away_team_id")))).list();
        Map<String, Map<String, String>> extras = new LinkedHashMap<>();
        db.sql("SELECT x.event_id, x.bookmaker, x.fetched_at FROM odds_extra_fetches x JOIN odds_events e ON e.id = x.event_id "
                + "WHERE e.sport = ?").params(Sql.values(sport))
                .query(Sql.map(rs -> extras.computeIfAbsent(rs.getString(1), k -> new LinkedHashMap<>()).put(rs.getString(2), rs.getString(3))))
                .list();
        // event -> bookmaker -> market -> prices, in order; and each bookmaker's title and each market's time
        Map<String, Map<String, Map<String, List<Price>>>> prices = new LinkedHashMap<>();
        Map<String, String> titles = new LinkedHashMap<>();
        Map<String, String> updated = new LinkedHashMap<>();
        db.sql("SELECT p.*, b.title AS bookmaker_title FROM odds_prices p JOIN odds_events e ON e.id = p.event_id "
                + "LEFT JOIN bookmakers b ON b.key = p.bookmaker WHERE e.sport = ? "
                + "ORDER BY p.event_id, CASE WHEN p.market IN ('h2h', 'totals', 'spreads') THEN 0 ELSE 1 END, p.position")
                .params(Sql.values(sport)).query(Sql.map(rs -> {
                    Double price = Store.doubleOrNull(rs, "price");
                    String book = rs.getString("bookmaker"), market = rs.getString("market");
                    if (book != null && market != null && Price.valid(price) && rs.getString("outcome") != null) {
                        titles.putIfAbsent(book, rs.getString("bookmaker_title"));
                        updated.putIfAbsent(rs.getString("event_id") + "/" + book + "/" + market, rs.getString("updated_at"));
                        prices.computeIfAbsent(rs.getString("event_id"), k -> new LinkedHashMap<>())
                                .computeIfAbsent(book, k -> new LinkedHashMap<>())
                                .computeIfAbsent(market, k -> new ArrayList<>())
                                .add(new Price(rs.getString("outcome"), rs.getString("description"), Store.doubleOrNull(rs, "line"), price));
                    }
                    return null;
                })).list();
        List<SavedMatch> out = new ArrayList<>();
        for (Row r : rows) {
            List<Bookmaker> books = new ArrayList<>();
            prices.getOrDefault(r.id(), Map.of()).forEach((book, markets) -> {
                List<Market> list = new ArrayList<>();
                markets.forEach((key, ps) -> list.add(new Market(key, updated.get(r.id() + "/" + book + "/" + key), ps)));
                books.add(new Bookmaker(book, titles.get(book), list));
            });
            Match m = new Match(r.id(), sport, r.title(), r.kickoff(), r.home(), r.away(), books);
            out.add(new SavedMatch(m, r.gameId(), r.homeId(), r.awayId(), extras.getOrDefault(r.id(), Map.of())));
        }
        return out;
    }
}
