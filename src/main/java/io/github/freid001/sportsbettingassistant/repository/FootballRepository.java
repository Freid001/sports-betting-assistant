package io.github.freid001.sportsbettingassistant.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.quartermaster.repository.Sql;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;

/**
 * Football stats in proper tables: competitions, teams (with badges and country), which teams are in which
 * competition, matches (results and fixtures), league tables, top scorers, squads and head to head.
 * <p>
 * GoalStats saves GOAL API's answers through here, in the JSON shapes football-data.org used (the app's first
 * stats source); the pages get the same shapes back, built from the tables, so the pages didn't have to change.
 */
@Repository
public class FootballRepository {

    private final Store store;
    private final JdbcClient db;   // the SQL (Sql: values stored as before)
    private final GameRepository games;
    private final PlayerRepository players;
    private final SquadTables squads;          // squads, and scorers found elsewhere
    private final HeadToHeadTables headToHead;  // previous meetings
    private final StandingsTables standings;    // league tables

    public FootballRepository(Store store) {
        this.store = store;
        this.db = JdbcClient.create(store.dataSource());
        this.games = new GameRepository(store);
        this.players = new PlayerRepository(store);
        this.squads = new SquadTables(store, db, players);
        this.headToHead = new HeadToHeadTables(store, db, this::matchTeams);
        this.standings = new StandingsTables(store, db, this);
    }

    // ---------------------------------------------------------------- league tables (StandingsTables)

    /** Saves GOAL API's own table for a competition. */
    public void saveStandings(String code, List<Map<String, Object>> rows) {
        standings.save(code, rows);
    }

    /** A competition's table, as the pages read it, if it can be made. */
    public Optional<StatsAnswers.Standings> standings(String code) {
        return standings.table(code);
    }

    // ---------------------------------------------------------------- squads (SquadTables)

    /** Saves a team's squad (see SquadTables.saveSquad). */
    public void saveSquad(long teamId, String apiJson) {
        squads.saveSquad(teamId, apiJson);
    }

    /** A team's squad by name, if saved. */
    public Optional<List<StatsAnswers.SquadPlayer>> squad(long teamId) {
        return squads.squad(teamId);
    }

    /** Top scorers of these teams missing from their saved squads, not looked up lately. */
    public List<Map<String, Object>> scorersMissingFromSquads(List<Long> teamIds) {
        return squads.scorersMissingFromSquads(teamIds);
    }

    /** Adds a player found elsewhere to a team's squad (null: not found), and notes the look-up. */
    public void addToSquad(long teamId, String scorerName, Map<String, Object> player) {
        squads.addToSquad(teamId, scorerName, player);
    }

    /** When a team's squad was last saved with its players' games and goals. */
    public Optional<Instant> squadSavedAt(long teamId) {
        return squads.squadSavedAt(teamId);
    }

    // ---------------------------------------------------------------- head to head (HeadToHeadTables)

    /** Saves head to head for a game: the totals and the last few meetings. */
    public void saveHeadToHead(long gameId, String apiJson) {
        headToHead.save(gameId, apiJson);
    }

    /** When head to head was last fetched for a game, if it has been. */
    public Optional<Instant> headToHeadSavedAt(long gameId) {
        return headToHead.savedAt(gameId);
    }

    /** Head to head for a game (the totals and the last few meetings), if saved. */
    public Optional<StatsAnswers.HeadToHead> headToHead(long gameId) {
        return headToHead.read(gameId);
    }

    // ---------------------------------------------------------------- saving API answers

    /** Saves a /competitions/{code}/matches answer (results or fixtures). */
    public void saveMatches(String code, String status, String apiJson) {
        Map<String, Object> body = JsonMaps.parse(apiJson);
        store.transaction(() -> {
            saveCompetition(code, JsonMaps.map(body.get("competition")));
            for (Map<String, Object> m : JsonMaps.maps(body.get("matches"))) {
                long apiId = JsonMaps.number(m.get("id"));
                Map<String, Object> home = JsonMaps.map(m.get("homeTeam")), away = JsonMaps.map(m.get("awayTeam"));
                Long homeId = whole(home.get("id")), awayId = whole(away.get("id"));
                if (apiId < 0 || homeId == null || awayId == null) {
                    continue;
                }
                saveTeam(home, null);
                saveTeam(away, null);
                // the game: found by GOAL API's apiId, else the same teams near this kick-off (an odds event seen
                // first), else new
                Optional<Long> game = games.link(GameRepository.GOAL_NUMBER, String.valueOf(apiId), code, JsonMaps.text(m.get("utcDate")),
                        homeId, awayId);
                if (game.isEmpty()) {
                    continue;
                }
                games.alsoKnownAs(game.get(), GameRepository.GOAL, JsonMaps.text(m.get("goalId")));
                Map<String, Object> score = JsonMaps.map(m.get("score"));
                Map<String, Object> ft = JsonMaps.map(score.get("fullTime")), ht = JsonMaps.map(score.get("halfTime"));
                db.sql("UPDATE games SET competition = ?, kickoff_at = ?, status = ?, stage = ?, grp = ?, matchday = ?, "
                        + "home_team_id = ?, away_team_id = ?, home_goals = ?, away_goals = ?, ht_home = ?, ht_away = ? "
                        + "WHERE id = ?").params(Sql.values(code, JsonMaps.text(m.get("utcDate")), JsonMaps.text(m.get("status")), JsonMaps.text(m.get("stage")),
                        JsonMaps.text(m.get("group")), whole(m.get("matchday")), homeId, awayId,
                        whole(ft.get("home")), whole(ft.get("away")), whole(ht.get("home")), whole(ht.get("away")),
                        game.get())).update();
            }
            store.markRefreshed(matchesName(code, status), Instant.now());
        });
    }

    /** Saves a /competitions/{code}/scorers answer (replaces that competition's list). */
    public void saveScorers(String code, String apiJson) {
        Map<String, Object> body = JsonMaps.parse(apiJson);
        Instant updated = when(JsonMaps.text(body.get("updatedAt")));
        store.transaction(() -> {
            if (updated != null) {
                store.markRefreshed("scorers-updated/" + code, updated);   // when GOAL API last updated the table
            }
            store.markRefreshed("scorers-read-v2/" + code, Instant.now());   // read since its update time is kept
            saveCompetition(code, JsonMaps.map(body.get("competition")));
            db.sql("DELETE FROM scorers WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> s : JsonMaps.maps(body.get("scorers"))) {
                Map<String, Object> player = JsonMaps.map(s.get("player")), team = JsonMaps.map(s.get("team"));
                long playerId = JsonMaps.number(player.get("id"));
                if (playerId < 0) {
                    continue;
                }
                saveTeam(team, null);
                String name = JsonMaps.text(player.get("name"));
                if (name == null) {
                    continue;
                }
                // GOAL API's playerKey is his player id (as in the squads): him by it, never by his name
                long id = players.scorer(String.valueOf(playerId), name);
                db.sql("UPDATE players SET position = COALESCE(position, ?) WHERE id = ?").params(Sql.values(position(player), id)).update();
                db.sql("INSERT OR REPLACE INTO scorers (competition, player_id, team_id, goals, assists, penalties, games) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?)").params(Sql.values(code, id, whole(team.get("id")), whole(s.get("goals")),
                        whole(s.get("assists")), whole(s.get("penalties")), whole(s.get("playedMatches")))).update();
            }
            store.markRefreshed("scorers/" + code, Instant.now());
        });
    }

    /** A time as GOAL API gives it ("2026-11-30T09:12:00Z", or "2026-11-30 09:12:00": UTC), or null. */
    static Instant when(String v) {
        if (v == null || v.isBlank()) {
            return null;
        }
        try {
            return Instant.parse(v);
        } catch (RuntimeException e) {
            try {
                return LocalDateTime.parse(v.trim().replace(' ', 'T')).toInstant(ZoneOffset.UTC);
            } catch (RuntimeException e2) {
                return null;
            }
        }
    }

    /** A name to compare: no accents, lower case, single spaces ("Pedro João" and "Pedro Joao" match). */
    public static String plainName(String name) {
        if (name == null) {
            return "";
        }
        return Normalizer.normalize(name, Normalizer.Form.NFD).replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
    }

    /** A count from the API (number or text), or null. */
    private static Long count(Object o) {
        long n = JsonMaps.number(o);
        return n < 0 ? null : n;
    }

    /** Teams with a saved fixture (SCHEDULED or TIMED) kicking off between now and {@code days} from now, soonest first. */
    public List<Long> teamsPlayingWithin(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT t FROM (SELECT home_team_id AS t, kickoff_at, status FROM games UNION ALL "
                        + "SELECT away_team_id, kickoff_at, status FROM games) WHERE t IS NOT NULL AND status IN ('SCHEDULED', 'TIMED') "
                        + "AND kickoff_at >= ? AND kickoff_at <= ? GROUP BY t ORDER BY MIN(kickoff_at), t").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString())).query(Sql.map(rs -> rs.getLong(1))).list();
    }

    /** A game coming up: its competition, kick-off and teams (ids and names). */
    public record UpcomingGame(String competition, Instant kickoff, long homeId, String home, long awayId, String away) {
    }

    /** Saved games kicking off in the next {@code days}, soonest first (call-breakdown: extra markets). */
    public List<UpcomingGame> upcomingGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, '') "
                        + "FROM games g LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new UpcomingGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6)))).list();
    }

    /** A saved game coming up that The Odds API lists: its competition, kick-off, teams and Odds API event id. */
    public record OddsGame(String competition, Instant kickoff, long homeId, String home, long awayId, String away, String event) {
    }

    /** Saved games kicking off in the next {@code days} that The Odds API lists, soonest first (Refresh Odds' extra markets). */
    public List<OddsGame> upcomingOddsGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, ''), s.source_id "
                        + "FROM games g JOIN game_sources s ON s.game_id = g.id AND s.source = 'odds' "
                        + "LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new OddsGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6), rs.getString(7)))).list();
    }

    /**
     * Saved games kicking off in the next {@code days} not matched to The Odds API yet (no event: a match result
     * refresh matches them), soonest first.
     */
    public List<OddsGame> upcomingGamesWithoutOdds(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.competition, g.kickoff_at, g.home_team_id, COALESCE(h.name, ''), g.away_team_id, COALESCE(a.name, '') "
                        + "FROM games g LEFT JOIN game_sources s ON s.game_id = g.id AND s.source = 'odds' "
                        + "LEFT JOIN teams h ON h.id = g.home_team_id LEFT JOIN teams a ON a.id = g.away_team_id "
                        + "WHERE s.game_id IS NULL AND g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "AND g.home_team_id IS NOT NULL AND g.away_team_id IS NOT NULL ORDER BY g.kickoff_at, g.id")
                .params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new OddsGame(rs.getString(1), Instant.parse(rs.getString(2)), rs.getLong(3),
                        rs.getString(4), rs.getLong(5), rs.getString(6), null))).list();
    }

    /** A team playing soon: its id, name and next kick-off. */
    public record TeamNext(long id, String name, Instant kickoff) {
    }

    /** The teams teamsPlayingWithin lists, in its order, with their names and next kick-off (call-breakdown). */
    public List<TeamNext> nextGames(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT g.t, COALESCE(tm.name, ''), MIN(g.kickoff_at) FROM (SELECT home_team_id AS t, kickoff_at, status FROM games UNION ALL "
                        + "SELECT away_team_id, kickoff_at, status FROM games) g LEFT JOIN teams tm ON tm.id = g.t "
                        + "WHERE g.t IS NOT NULL AND g.status IN ('SCHEDULED', 'TIMED') AND g.kickoff_at >= ? AND g.kickoff_at <= ? "
                        + "GROUP BY g.t ORDER BY MIN(g.kickoff_at), g.t").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString()))
                .query(Sql.map(rs -> new TeamNext(rs.getLong(1), rs.getString(2), Instant.parse(rs.getString(3))))).list();
    }

    /** Whether GOAL API's game apiId is already saved as finished (its score won't change). */
    public boolean savedFinished(long apiId) {
        return Sql.first(db.sql("SELECT 1 FROM game_sources s JOIN games g ON g.id = s.game_id WHERE s.source = 'goal-number' "
                + "AND s.source_id = ? AND g.status = 'FINISHED'").params(Sql.values(String.valueOf(apiId))).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /** How many top scorers (any competition's list) these teams have. */
    public int scorersOf(List<Long> teamIds) {
        int n = 0;
        for (long teamId : teamIds) {
            n += Sql.first(db.sql("SELECT COUNT(DISTINCT player_id) FROM scorers WHERE team_id = ?").params(Sql.values(teamId)).query(Sql.map(rs -> rs.getInt(1))).list()).orElse(0);
        }
        return n;
    }

    /** A game that has kicked off: its competition, our id, and its teams' ids (null: not known). */
    public record KickedOff(String competition, long id, Long homeId, Long awayId) {
    }

    /** Saved games that kicked off after {@code from} and by {@code to}; only those still without a result if {@code waiting}. */
    public List<KickedOff> kickedOff(Instant from, Instant to, boolean waiting) {
        return db.sql("SELECT competition, id, home_team_id, away_team_id FROM games WHERE kickoff_at > ? AND kickoff_at <= ?"
                        + (waiting ? " AND status IN ('SCHEDULED', 'TIMED', 'IN_PLAY', 'PAUSED', 'LIVE')" : "") + " ORDER BY kickoff_at, id")
                .params(Sql.values(from.toString(), to.toString()))
                .query(Sql.map(rs -> new KickedOff(rs.getString(1), rs.getLong(2), rs.getObject(3) == null ? null : rs.getLong(3),
                        rs.getObject(4) == null ? null : rs.getLong(4)))).list();
    }

    /** Whether a competition has a saved game kicking off between these times (finished or not). */
    public boolean playedBetween(String code, Instant from, Instant to) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at > ? AND kickoff_at <= ? LIMIT 1").params(Sql.values(code, from.toString(), to.toString())).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /**
     * Whether a competition has a game that kicked off between {@code from} and {@code to} and still has no result
     * (not finished, postponed or cancelled): its result is still to come from GOAL API.
     */
    public boolean awaitingResult(String code, Instant from, Instant to) {
        return Sql.first(db.sql("SELECT 1 FROM games WHERE competition = ? AND kickoff_at > ? AND kickoff_at <= ? "
                        + "AND status IN ('SCHEDULED', 'TIMED', 'IN_PLAY', 'PAUSED', 'LIVE') LIMIT 1").params(Sql.values(code, from.toString(), to.toString())).query(Sql.map(rs -> rs.getInt(1))).list()).isPresent();
    }

    /** How many finished games are saved for a competition (its results so far this season). */
    public int finishedGames(String code) {
        List<Integer> n = db.sql("SELECT COUNT(*) FROM games WHERE competition = ? AND status = 'FINISHED'").params(Sql.values(code)).query(Sql.map(rs -> rs.getInt(1))).list();
        return n.isEmpty() ? 0 : n.get(0);
    }

    /** Competitions with a saved fixture (SCHEDULED or TIMED) kicking off between now and {@code days} from now. */
    public List<String> competitionsPlayingWithin(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT DISTINCT competition FROM games WHERE status IN ('SCHEDULED', 'TIMED') "
                        + "AND kickoff_at >= ? AND kickoff_at <= ? ORDER BY competition").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString())).query(Sql.map(rs -> rs.getString(1))).list();
    }

    /** A player's role: "position" (e.g. "Attacker"), or "section" (e.g. "Centre-Forward") when position is empty. */
    public static String position(Map<String, Object> player) {
        String position = JsonMaps.text(player.get("position"));
        return position != null && !position.isBlank() ? position : JsonMaps.text(player.get("section"));
    }

    /** Saves a /competitions/{code}/teams answer: the teams with crests and country, and who is in it. */
    public void saveTeams(String code, String apiJson) {
        Map<String, Object> body = JsonMaps.parse(apiJson);
        store.transaction(() -> {
            saveCompetition(code, JsonMaps.map(body.get("competition")));
            db.sql("DELETE FROM competition_teams WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> t : JsonMaps.maps(body.get("teams"))) {
                if (saveTeam(t, JsonMaps.text(JsonMaps.map(t.get("area")).get("name")))) {
                    db.sql("INSERT OR IGNORE INTO competition_teams (competition, team_id) VALUES (?, ?)").params(Sql.values(code, JsonMaps.number(t.get("id")))).update();
                }
            }
            store.markRefreshed("teams/" + code, Instant.now());
        });
    }

    private void saveCompetition(String code, Map<String, Object> c) {
        db.sql("INSERT INTO competitions (code, name, type) VALUES (?, ?, ?) ON CONFLICT(code) DO UPDATE SET "
                + "name = COALESCE(excluded.name, name), type = COALESCE(excluded.type, type)").params(Sql.values(code, JsonMaps.text(c.get("name")), JsonMaps.text(c.get("type")))).update();
    }

    /** Adds or updates a team (keeps what we already know if this answer leaves something out). */
    private boolean saveTeam(Map<String, Object> t, String country) {
        long id = JsonMaps.number(t.get("id"));
        String name = JsonMaps.text(t.get("name"));
        if (id < 0 || name == null) {
            return false;
        }
        db.sql("INSERT INTO teams (id, name, short_name, tla, crest, country) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET name = excluded.name, short_name = COALESCE(excluded.short_name, short_name), "
                + "tla = COALESCE(excluded.tla, tla), crest = COALESCE(excluded.crest, crest), "
                + "country = COALESCE(excluded.country, country)").params(Sql.values(id, name, JsonMaps.text(t.get("shortName")), JsonMaps.text(t.get("tla")), JsonMaps.text(t.get("crest")), country)).update();
        return true;
    }

    // ---------------------------------------------------------------- reading, in the API's shapes

    // ---------------------------------------------------------------- GOAL API ids, names, tables

    /** Remembers a team's GOAL API id (e.g. "cmr7hvaw63yv...") for our id. */
    public void saveGoalId(String goalId, long teamId) {
        db.sql("INSERT OR REPLACE INTO goal_teams (goal_id, team_id) VALUES (?, ?)").params(Sql.values(goalId, teamId)).update();
    }

    /** Our team id for a GOAL API team id, if that team was saved. */
    public Optional<Long> teamIdForGoal(String goalId) {
        return goalId == null ? Optional.empty()
                : Sql.first(db.sql("SELECT team_id FROM goal_teams WHERE goal_id = ?").params(Sql.values(goalId)).query(Sql.map(rs -> rs.getLong(1))).list());
    }

    /** When a team last played: its latest FINISHED game's kick-off (empty if none is saved). */
    public Optional<Instant> lastPlayed(long teamId) {
        return Sql.first(db.sql("SELECT MAX(kickoff_at) FROM games WHERE status = 'FINISHED' AND (home_team_id = ? OR away_team_id = ?)")
                .params(Sql.values(teamId, teamId)).query(Sql.map(rs -> rs.getString(1))).list()).map(Instant::parse);
    }

    /** A team's GOAL API id, if known. */
    public Optional<String> goalId(long teamId) {
        return Sql.first(db.sql("SELECT goal_id FROM goal_teams WHERE team_id = ? LIMIT 1").params(Sql.values(teamId)).query(Sql.map(rs -> rs.getString(1))).list());
    }

    /** A saved fixture's home and away team ids. */
    public Optional<long[]> matchTeams(long matchId) {
        return Sql.first(db.sql("SELECT home_team_id, away_team_id FROM games WHERE id = ?").params(Sql.values(matchId)).query(Sql.map(rs -> new long[] {rs.getLong(1), rs.getLong(2)})).list());
    }

    /** A team by GOAL API's name for it ("Manchester City"), preferring the competition's own teams. */
    public Optional<Map<String, Object>> teamByName(String code, String name) {
        String same = "(LOWER(t.short_name) = LOWER(?) OR LOWER(t.name) = LOWER(?))";
        Optional<Map<String, Object>> t = Sql.first(db.sql("SELECT t.* FROM teams t JOIN competition_teams c ON c.team_id = t.id "
                + "WHERE c.competition = ? AND " + same + " LIMIT 1").params(Sql.values(code, name, name)).query(Sql.map(FootballRepository::team)).list());
        return t.isPresent() ? t : Sql.first(db.sql("SELECT t.* FROM teams t WHERE " + same + " LIMIT 1").params(Sql.values(name, name)).query(Sql.map(FootballRepository::team)).list());
    }

    /** A competition's teams with their badges, if its crests were saved. */
    public Optional<StatsAnswers.Teams> teams(String code) {
        if (store.refreshedAt("teams/" + code).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(new StatsAnswers.Teams(db.sql("SELECT t.* FROM teams t JOIN competition_teams c ON c.team_id = t.id "
                + "WHERE c.competition = ? ORDER BY t.name").params(Sql.values(code)).query(Sql.map(FootballRepository::crestTeam)).list(), null));
    }

    /** Every saved team, from all competitions. */
    public List<StatsAnswers.CrestTeam> allTeams() {
        return db.sql("SELECT * FROM teams ORDER BY name").query(Sql.map(FootballRepository::crestTeam)).list();
    }

    private static StatsAnswers.CrestTeam crestTeam(ResultSet rs) throws SQLException {
        return new StatsAnswers.CrestTeam(rs.getLong("id"), rs.getString("name"), rs.getString("short_name"),
                rs.getString("tla"), rs.getString("crest"), new StatsAnswers.Area(rs.getString("country")));
    }

    /** Clubs (or countries) that have played in a competition, for the Favourites list. */
    public List<Map<String, Object>> teamsPlayingIn(String code) {
        String since = seasonFrom(code);   // this season's (last season's relegated clubs aren't in it now)
        return db.sql("SELECT * FROM teams WHERE id IN (SELECT home_team_id FROM games WHERE competition = ? AND kickoff_at >= ? "
                + "UNION SELECT away_team_id FROM games WHERE competition = ? AND kickoff_at >= ?) ORDER BY name").params(Sql.values(code, since, code, since)).query(Sql.map(FootballRepository::team)).list();
    }

    /** A competition's results (FINISHED) or fixtures (SCHEDULED), if they were saved. */
    public Optional<List<StatsAnswers.Match>> competitionMatches(String code, String status) {
        if (store.refreshedAt(matchesName(code, status)).isEmpty()) {
            return Optional.empty();
        }
        // football-data's "SCHEDULED" fixtures include ones with a confirmed time (status TIMED)
        String statuses = "SCHEDULED".equals(status) ? "('SCHEDULED', 'TIMED')" : "('" + status.replaceAll("[^A-Z_]", "") + "')";
        // results: this season's only (last season's are kept for the goals model, spec 001)
        String since = "SCHEDULED".equals(status) ? "" : seasonFrom(code);
        return Optional.of(matches("WHERE m.competition = ? AND m.status IN " + statuses + " AND m.kickoff_at >= ? ORDER BY m.kickoff_at",
                code, since));
    }

    /** How many finished games of a competition are saved from this time on (ISO-8601), e.g. this season's. */
    public long finishedSince(String code, String since) {
        return Sql.first(db.sql("SELECT COUNT(*) FROM games WHERE competition = ? AND status = 'FINISHED' AND kickoff_at >= ?").params(Sql.values(code, since)).query(Sql.map(rs -> rs.getLong(1))).list()).orElse(0L);
    }

    /**
     * When a competition's season began: 1 July before its newest saved result (European seasons run July to June).
     * Out of season, that's still the season just played. "" with no results (everything counts).
     */
    String seasonFrom(String code) {
        String newest = Sql.first(db.sql("SELECT MAX(kickoff_at) FROM games WHERE competition = ? AND status = 'FINISHED'").params(Sql.values(code)).query(Sql.map(rs -> rs.getString(1))).list()).orElse(null);
        if (newest == null || newest.length() < 7) {
            return "";
        }
        int year = Integer.parseInt(newest.substring(0, 4)), month = Integer.parseInt(newest.substring(5, 7));
        return (month >= 7 ? year : year - 1) + "-07-01T00:00:00Z";
    }

    /**
     * A team's last 120 finished matches in every saved competition, newest first: the goals model takes every one
     * from the year before kick-off (spec 001; it was the last 30).
     */
    public Optional<List<StatsAnswers.Match>> teamResults(long teamId) {
        List<StatsAnswers.Match> list = matches("WHERE m.status = 'FINISHED' AND (m.home_team_id = ? OR m.away_team_id = ?) "
                + "ORDER BY m.kickoff_at DESC LIMIT 120", teamId, teamId);
        return list.isEmpty() ? Optional.empty() : Optional.of(list);
    }

    /** A scorer table saved before its update time was kept: to read once more (Refresh Matches). */
    public boolean scorersNeedReread(String code) {
        return store.refreshedAt("scorers/" + code).isPresent() && store.refreshedAt("scorers-read-v2/" + code).isEmpty();
    }

    /** A competition's top scorers, most goals first, if saved. */
    public Optional<StatsAnswers.Scorers> scorers(String code) {
        if (store.refreshedAt("scorers/" + code).isEmpty()) {
            return Optional.empty();
        }
        List<StatsAnswers.Scorer> list = db.sql("SELECT s.*, p.name AS player, p.position, t.name AS team_name, "
                + "t.short_name AS team_short FROM scorers s JOIN players p ON p.id = s.player_id "
                + "LEFT JOIN teams t ON t.id = s.team_id WHERE s.competition = ? ORDER BY s.goals DESC, p.name").params(Sql.values(code)).query(Sql.map(rs ->
                    new StatsAnswers.Scorer(
                            // our player id (the same in the squads); position: null until the next Refresh Matches
                            new StatsAnswers.ScorerPlayer(rs.getLong("player_id"), rs.getString("player"), rs.getString("position")),
                            new StatsAnswers.TeamName(Store.longOrNull(rs, "team_id"), rs.getString("team_name"), rs.getString("team_short")),
                            Store.longOrNull(rs, "goals"), Store.longOrNull(rs, "assists"), Store.longOrNull(rs, "penalties"),
                            Store.longOrNull(rs, "games")))).list();
        // updatedAt: when GOAL API last updated it (null: not said): a table from before this season is last season's
        // (the page then goes by the squads' own seasons)
        return Optional.of(new StatsAnswers.Scorers(new StatsAnswers.CompetitionName(code, competitionName(code)), list,
                store.refreshedAt("scorers-updated/" + code).map(Instant::toString).orElse(null)));
    }

    /** The countries of a competition's teams (from its crest list), e.g. to find which leagues they play in. */
    public List<String> countries(String code) {
        return db.sql("SELECT DISTINCT t.country FROM teams t JOIN competition_teams c ON c.team_id = t.id "
                + "WHERE c.competition = ? AND t.country IS NOT NULL").params(Sql.values(code)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    // ---------------------------------------------------------------- helpers

    private List<StatsAnswers.Match> matches(String where, Object... args) {
        return db.sql("SELECT m.*, c.name AS comp_name, c.type AS comp_type, "
                + "h.name AS h_name, h.short_name AS h_short, h.tla AS h_tla, h.crest AS h_crest, "
                + "a.name AS a_name, a.short_name AS a_short, a.tla AS a_tla, a.crest AS a_crest "
                + "FROM games m LEFT JOIN competitions c ON c.code = m.competition "
                + "LEFT JOIN teams h ON h.id = m.home_team_id LEFT JOIN teams a ON a.id = m.away_team_id " + where).params(Sql.values(args)).query(Sql.map(FootballRepository::match)).list();
    }

    private static StatsAnswers.Match match(ResultSet rs) throws SQLException {
        return new StatsAnswers.Match(rs.getLong("id"), rs.getString("kickoff_at"), rs.getString("status"),
                rs.getString("stage"), rs.getString("grp"), Store.longOrNull(rs, "matchday"),
                new StatsAnswers.MatchCompetition(rs.getString("competition"), rs.getString("comp_name"), rs.getString("comp_type")),
                side(rs, "home_team_id", "h_"), side(rs, "away_team_id", "a_"),
                new StatsAnswers.Score(new StatsAnswers.Goals(Store.longOrNull(rs, "home_goals"), Store.longOrNull(rs, "away_goals")),
                        new StatsAnswers.Goals(Store.longOrNull(rs, "ht_home"), Store.longOrNull(rs, "ht_away"))));
    }

    private static StatsAnswers.MatchTeam side(ResultSet rs, String idColumn, String prefix) throws SQLException {
        return new StatsAnswers.MatchTeam(Store.longOrNull(rs, idColumn), rs.getString(prefix + "name"),
                rs.getString(prefix + "short"), rs.getString(prefix + "tla"), rs.getString(prefix + "crest"));
    }

    private static Map<String, Object> team(ResultSet rs) throws SQLException {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("id", rs.getLong("id"));
        t.put("name", rs.getString("name"));
        t.put("shortName", rs.getString("short_name"));
        t.put("tla", rs.getString("tla"));
        t.put("crest", rs.getString("crest"));
        return t;
    }

    String competitionName(String code) {
        return Sql.first(db.sql("SELECT COALESCE(name, code) FROM competitions WHERE code = ?").params(Sql.values(code)).query(Sql.map(rs -> rs.getString(1))).list())
                .orElse(code);
    }

    static Long whole(Object o) {
        long n = JsonMaps.number(o);
        return o == null || n == -1 && !"-1".equals(String.valueOf(o)) ? null : n;
    }

    static String matchesName(String code, String status) {
        return "matches/" + code + "/" + status;
    }
}
