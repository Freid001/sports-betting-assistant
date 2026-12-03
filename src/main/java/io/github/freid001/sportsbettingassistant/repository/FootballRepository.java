package io.github.freid001.sportsbettingassistant.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.Normalizer;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import io.github.clockworkcastle.quartermaster.json.Json;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.TeamNames;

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

    public FootballRepository(Store store) {
        this.store = store;
        this.db = JdbcClient.create(store.dataSource());
        this.games = new GameRepository(store);
        this.players = new PlayerRepository(store);
    }

    // ---------------------------------------------------------------- saving API answers

    /** Saves a /competitions/{code}/matches answer (results or fixtures). */
    public void saveMatches(String code, String status, String apiJson) {
        Map<String, Object> body = Json.parse(apiJson);
        store.transaction(() -> {
            saveCompetition(code, Json.map(body.get("competition")));
            for (Map<String, Object> m : Json.maps(body.get("matches"))) {
                long apiId = Json.number(m.get("id"));
                Map<String, Object> home = Json.map(m.get("homeTeam")), away = Json.map(m.get("awayTeam"));
                Long homeId = whole(home.get("id")), awayId = whole(away.get("id"));
                if (apiId < 0 || homeId == null || awayId == null) {
                    continue;
                }
                saveTeam(home, null);
                saveTeam(away, null);
                // the game: found by GOAL API's apiId, else the same teams near this kick-off (an odds event seen
                // first), else new
                Optional<Long> game = games.link(GameRepository.GOAL_NUMBER, String.valueOf(apiId), code, Json.text(m.get("utcDate")),
                        homeId, awayId);
                if (game.isEmpty()) {
                    continue;
                }
                games.alsoKnownAs(game.get(), GameRepository.GOAL, Json.text(m.get("goalId")));
                Map<String, Object> score = Json.map(m.get("score"));
                Map<String, Object> ft = Json.map(score.get("fullTime")), ht = Json.map(score.get("halfTime"));
                db.sql("UPDATE games SET competition = ?, kickoff_at = ?, status = ?, stage = ?, grp = ?, matchday = ?, "
                        + "home_team_id = ?, away_team_id = ?, home_goals = ?, away_goals = ?, ht_home = ?, ht_away = ? "
                        + "WHERE id = ?").params(Sql.values(code, Json.text(m.get("utcDate")), Json.text(m.get("status")), Json.text(m.get("stage")),
                        Json.text(m.get("group")), whole(m.get("matchday")), homeId, awayId,
                        whole(ft.get("home")), whole(ft.get("away")), whole(ht.get("home")), whole(ht.get("away")),
                        game.get())).update();
            }
            store.markRefreshed(matchesName(code, status), Instant.now());
        });
    }

    /** Saves a /competitions/{code}/scorers answer (replaces that competition's list). */
    public void saveScorers(String code, String apiJson) {
        Map<String, Object> body = Json.parse(apiJson);
        Instant updated = when(Json.text(body.get("updatedAt")));
        store.transaction(() -> {
            if (updated != null) {
                store.markRefreshed("scorers-updated/" + code, updated);   // when GOAL API last updated the table
            }
            store.markRefreshed("scorers-read-v2/" + code, Instant.now());   // read since its update time is kept
            saveCompetition(code, Json.map(body.get("competition")));
            db.sql("DELETE FROM scorers WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> s : Json.maps(body.get("scorers"))) {
                Map<String, Object> player = Json.map(s.get("player")), team = Json.map(s.get("team"));
                long playerId = Json.number(player.get("id"));
                if (playerId < 0) {
                    continue;
                }
                saveTeam(team, null);
                String name = Json.text(player.get("name"));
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

    /**
     * Saves a /teams/{id} answer's squad: every player, his position and season (replaces that team's squad, but keeps
     * the players we found elsewhere in GOAL API, see addToSquad; one the squad now lists is the same player).
     */
    public void saveSquad(long teamId, String apiJson) {
        Map<String, Object> body = Json.parse(apiJson);
        store.transaction(() -> {
            db.sql("DELETE FROM player_season_stats WHERE team_id = ? AND player_id IN "
                    + "(SELECT player_id FROM team_players WHERE team_id = ? AND looked_up = 0)").params(Sql.values(teamId, teamId)).update();
            db.sql("DELETE FROM team_players WHERE team_id = ? AND looked_up = 0").params(Sql.values(teamId)).update();
            for (Map<String, Object> p : Json.maps(body.get("squad"))) {
                long apiId = Json.number(p.get("id"));
                String name = Json.text(p.get("name"));
                if (apiId < 0 || name == null) {
                    continue;
                }
                long id = players.link(PlayerRepository.GOAL, String.valueOf(apiId), teamId, name);
                players.saveAtTeam(teamId, id, name, position(p), Json.map(p.get("stats")), false);
            }
            store.markRefreshed("squad/" + teamId, Instant.now());
            store.markRefreshed("squad-photos/" + teamId, Instant.now());
        });
    }

    /** {"squad":[{"id","name","position","games","goals","shots","stats"}]} by name, if saved (id: our player id). */
    public Optional<String> squadJson(long teamId) {
        if (store.refreshedAt("squad/" + teamId).isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Json.write(Map.of("squad", players.squad(teamId))));
    }

    /**
     * Top scorers (in the saved scorer lists) of these teams who aren't in their team's saved squad: GOAL API files
     * some players (often internationals, e.g. Cole Palmer under England) under another team. [{teamId, teamName,
     * name}], skipping ones looked up in the last 3 days (since the squad was last saved).
     */
    public List<Map<String, Object>> scorersMissingFromSquads(List<Long> teamIds) {
        List<Map<String, Object>> out = new ArrayList<>();
        Instant recently = Instant.now().minus(Duration.ofDays(3));
        for (long teamId : teamIds) {
            if (store.refreshedAt("squad/" + teamId).isEmpty()) {
                continue;
            }
            Instant saved = store.refreshedAt("squad/" + teamId).orElse(Instant.EPOCH);
            String teamName = Sql.first(db.sql("SELECT name FROM teams WHERE id = ?").params(Sql.values(teamId)).query(Sql.map(rs -> rs.getString(1))).list()).orElse(null);
            for (String[] who : db.sql("SELECT DISTINCT p.name, (SELECT x.source_id FROM player_sources x WHERE "
                    + "x.player_id = p.id AND x.source = 'goal' LIMIT 1) FROM scorers s JOIN players p ON p.id = s.player_id "
                    + "WHERE s.team_id = ? AND NOT EXISTS (SELECT 1 FROM team_players t WHERE t.team_id = s.team_id "
                    + "AND t.player_id = s.player_id)").params(Sql.values(teamId)).query(Sql.map(rs -> new String[] {rs.getString(1), rs.getString(2)})).list()) {
                String name = who[0];
                boolean looked = store.refreshedAt(lookupName(teamId, name))
                        .map(t -> t.isAfter(recently) && !t.isBefore(saved)).orElse(false);
                if (!looked) {
                    Map<String, Object> m = new LinkedHashMap<>();
                    m.put("teamId", teamId);
                    m.put("teamName", teamName);
                    m.put("name", name);
                    m.put("apiId", who[1]);   // GOAL API's player id for him (the scorer table's playerKey): the look-up's
                    out.add(m);
                }
            }
        }
        return out;
    }

    /**
     * Adds a player found elsewhere in GOAL API to a team's saved squad (position, season stats if they're his club
     * season), and notes that he was looked up (found or not) so he isn't looked up again for 3 days.
     */
    public void addToSquad(long teamId, String scorerName, Map<String, Object> player) {
        store.transaction(() -> {
            if (player != null) {
                long id = players.link(PlayerRepository.GOAL, String.valueOf(Json.number(player.get("id"))), teamId, scorerName);
                players.saveAtTeam(teamId, id, scorerName, Json.text(player.get("position")), Json.map(player.get("stats")), true);
            }
            store.markRefreshed(lookupName(teamId, scorerName), Instant.now());
        });
    }

    /**
     * Player lookups (see addToSquad); v2: another team's numbers are no longer kept as his club season; v3: a name
     * matched by its initial alone at another club is no one (migration 10 cleared the ones looked up before).
     */
    private static final String LOOKUP = "player-lookup-v3/";

    private static String lookupName(long teamId, String name) {
        return LOOKUP + teamId + "/" + plainName(name);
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

    /** When a team's squad was last saved with its players' games and goals (older squads count as not saved). */
    public Optional<Instant> squadSavedAt(long teamId) {
        return store.refreshedAt("squad-photos/" + teamId);
    }

    /** A count from the API (number or text), or null. */
    private static Long count(Object o) {
        long n = Json.number(o);
        return n < 0 ? null : n;
    }

    /** Teams with a saved fixture (SCHEDULED or TIMED) kicking off between now and {@code days} from now. */
    public List<Long> teamsPlayingWithin(int days) {
        Instant now = Instant.now();
        return db.sql("SELECT DISTINCT t FROM (SELECT home_team_id AS t, kickoff_at, status FROM games UNION ALL "
                        + "SELECT away_team_id, kickoff_at, status FROM games) WHERE t IS NOT NULL AND status IN ('SCHEDULED', 'TIMED') "
                        + "AND kickoff_at >= ? AND kickoff_at <= ? ORDER BY t").params(Sql.values(now.toString(), now.plus(Duration.ofDays(days)).toString())).query(Sql.map(rs -> rs.getLong(1))).list();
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
        String position = Json.text(player.get("position"));
        return position != null && !position.isBlank() ? position : Json.text(player.get("section"));
    }

    /** Saves a /competitions/{code}/teams answer: the teams with crests and country, and who is in it. */
    public void saveTeams(String code, String apiJson) {
        Map<String, Object> body = Json.parse(apiJson);
        store.transaction(() -> {
            saveCompetition(code, Json.map(body.get("competition")));
            db.sql("DELETE FROM competition_teams WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> t : Json.maps(body.get("teams"))) {
                if (saveTeam(t, Json.text(Json.map(t.get("area")).get("name")))) {
                    db.sql("INSERT OR IGNORE INTO competition_teams (competition, team_id) VALUES (?, ?)").params(Sql.values(code, Json.number(t.get("id")))).update();
                }
            }
            store.markRefreshed("teams/" + code, Instant.now());
        });
    }

    private void saveCompetition(String code, Map<String, Object> c) {
        db.sql("INSERT INTO competitions (code, name, type) VALUES (?, ?, ?) ON CONFLICT(code) DO UPDATE SET "
                + "name = COALESCE(excluded.name, name), type = COALESCE(excluded.type, type)").params(Sql.values(code, Json.text(c.get("name")), Json.text(c.get("type")))).update();
    }

    /** Adds or updates a team (keeps what we already know if this answer leaves something out). */
    private boolean saveTeam(Map<String, Object> t, String country) {
        long id = Json.number(t.get("id"));
        String name = Json.text(t.get("name"));
        if (id < 0 || name == null) {
            return false;
        }
        db.sql("INSERT INTO teams (id, name, short_name, tla, crest, country) VALUES (?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT(id) DO UPDATE SET name = excluded.name, short_name = COALESCE(excluded.short_name, short_name), "
                + "tla = COALESCE(excluded.tla, tla), crest = COALESCE(excluded.crest, crest), "
                + "country = COALESCE(excluded.country, country)").params(Sql.values(id, name, Json.text(t.get("shortName")), Json.text(t.get("tla")), Json.text(t.get("crest")), country)).update();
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

    /**
     * Saves a league table (replaces that competition's). Rows: teamId, teamName, position, played, won, draw,
     * lost, goalsFor, goalsAgainst, points, group.
     */
    public void saveStandings(String code, List<Map<String, Object>> rows) {
        store.transaction(() -> {
            db.sql("DELETE FROM standings WHERE competition = ?").params(Sql.values(code)).update();
            for (Map<String, Object> r : rows) {
                // the team is in teams (its name there, not copied here)
                db.sql("INSERT OR IGNORE INTO teams (id, name) VALUES (?, ?)").params(Sql.values(r.get("teamId"),
                        r.get("teamName") == null ? String.valueOf(r.get("teamId")) : r.get("teamName"))).update();
                db.sql("INSERT OR REPLACE INTO standings (competition, team_id, position, played, won, draw, "
                        + "lost, goals_for, goals_against, points, grp) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(code, r.get("teamId"), r.get("position"), r.get("played"), r.get("won"),
                        r.get("draw"), r.get("lost"), r.get("goalsFor"), r.get("goalsAgainst"), r.get("points"), r.get("group"))).update();
            }
            store.markRefreshed("standings/" + code, Instant.now());
        });
    }

    /** {"teams":[{id, name, shortName, tla, crest, area:{name}}]} for a competition, if its crests were saved. */
    public Optional<String> teamsJson(String code) {
        if (store.refreshedAt("teams/" + code).isEmpty()) {
            return Optional.empty();
        }
        List<Map<String, Object>> teams = db.sql("SELECT t.* FROM teams t JOIN competition_teams c ON c.team_id = t.id "
                + "WHERE c.competition = ? ORDER BY t.name").params(Sql.values(code)).query(Sql.map(rs -> {
                    Map<String, Object> t = team(rs);
                    Map<String, Object> area = new LinkedHashMap<>();
                    area.put("name", rs.getString("country"));
                    t.put("area", area);
                    return t;
                })).list();
        return Optional.of(Json.write(Map.of("teams", teams)));
    }

    /** Every saved team, from all competitions. */
    public List<Map<String, Object>> allTeams() {
        List<Map<String, Object>> teams = db.sql("SELECT * FROM teams ORDER BY name").query(Sql.map(rs -> {
            Map<String, Object> t = team(rs);
            Map<String, Object> area = new LinkedHashMap<>();
            area.put("name", rs.getString("country"));
            t.put("area", area);
            return t;
        })).list();
        return teams;
    }

    /** Clubs (or countries) that have played in a competition, for the Favourites list. */
    public List<Map<String, Object>> teamsPlayingIn(String code) {
        String since = seasonFrom(code);   // this season's (last season's relegated clubs aren't in it now)
        return db.sql("SELECT * FROM teams WHERE id IN (SELECT home_team_id FROM games WHERE competition = ? AND kickoff_at >= ? "
                + "UNION SELECT away_team_id FROM games WHERE competition = ? AND kickoff_at >= ?) ORDER BY name").params(Sql.values(code, since, code, since)).query(Sql.map(FootballRepository::team)).list();
    }

    /** {"matches":[...]} for a competition and status (FINISHED or SCHEDULED), if they were saved. */
    public Optional<String> matchesJson(String code, String status) {
        if (store.refreshedAt(matchesName(code, status)).isEmpty()) {
            return Optional.empty();
        }
        // football-data's "SCHEDULED" fixtures include ones with a confirmed time (status TIMED)
        String statuses = "SCHEDULED".equals(status) ? "('SCHEDULED', 'TIMED')" : "('" + status.replaceAll("[^A-Z_]", "") + "')";
        // results: this season's only (last season's are kept for the goals model, spec 001)
        String since = "SCHEDULED".equals(status) ? "" : seasonFrom(code);
        return Optional.of(Json.write(Map.of("matches", matches(
                "WHERE m.competition = ? AND m.status IN " + statuses + " AND m.kickoff_at >= ? ORDER BY m.kickoff_at", code, since))));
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
     * A team's last 120 finished matches in every saved competition, newest first, as {"matches":[...]}: the goals
     * model takes every one from the year before kick-off (spec 001; it was the last 30).
     */
    public Optional<String> teamResults(long teamId) {
        List<Map<String, Object>> list = matches("WHERE m.status = 'FINISHED' AND (m.home_team_id = ? OR m.away_team_id = ?) "
                + "ORDER BY m.kickoff_at DESC LIMIT 120", teamId, teamId);
        return list.isEmpty() ? Optional.empty() : Optional.of(Json.write(Map.of("matches", list)));
    }

    /**
     * A league table: GOAL API's own if saved, else worked out from saved results (league / group games only,
     * not knockouts), in football-data.org's standings format: points, then goal difference, then goals scored.
     */
    public Optional<String> standingsJson(String code) {
        Optional<String> saved = savedStandingsJson(code);
        if (saved.isPresent()) {
            return saved;
        }
        if (store.refreshedAt(matchesName(code, "FINISHED")).isEmpty()) {
            return Optional.empty();
        }
        String since = seasonFrom(code);   // this season's games only (last season's are kept for the goals model)
        String games = "SELECT %s AS team_id, %s AS gf, %s AS ga FROM games WHERE competition = ? AND status = 'FINISHED' "
                + "AND kickoff_at >= '" + since + "' "
                + "AND home_goals IS NOT NULL AND away_goals IS NOT NULL "
                + "AND (stage IS NULL OR stage IN ('REGULAR_SEASON', 'LEAGUE_STAGE', 'GROUP_STAGE'))";
        List<Map<String, Object>> table = db.sql("WITH r AS ("
                + games.formatted("home_team_id", "home_goals", "away_goals") + " UNION ALL "
                + games.formatted("away_team_id", "away_goals", "home_goals") + ") "
                + "SELECT r.team_id, t.name, t.short_name, COUNT(*) AS played, SUM(gf > ga) AS won, SUM(gf = ga) AS draw, "
                + "SUM(gf < ga) AS lost, SUM(CASE WHEN gf > ga THEN 3 WHEN gf = ga THEN 1 ELSE 0 END) AS points, "
                + "SUM(gf) AS goals_for, SUM(ga) AS goals_against, SUM(gf - ga) AS goal_difference "
                + "FROM r LEFT JOIN teams t ON t.id = r.team_id GROUP BY r.team_id "
                + "ORDER BY points DESC, goal_difference DESC, goals_for DESC, t.name").params(Sql.values(code, code)).query(Sql.map(rs -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    Map<String, Object> team = new LinkedHashMap<>();
                    team.put("id", rs.getLong("team_id"));
                    team.put("name", rs.getString("name"));
                    team.put("shortName", rs.getString("short_name"));
                    row.put("position", 0);
                    row.put("team", team);
                    row.put("playedGames", rs.getInt("played"));
                    row.put("won", rs.getInt("won"));
                    row.put("draw", rs.getInt("draw"));
                    row.put("lost", rs.getInt("lost"));
                    row.put("points", rs.getInt("points"));
                    row.put("goalsFor", rs.getInt("goals_for"));
                    row.put("goalsAgainst", rs.getInt("goals_against"));
                    row.put("goalDifference", rs.getInt("goal_difference"));
                    return row;
                })).list();
        for (int i = 0; i < table.size(); i++) {
            table.get(i).put("position", i + 1);
        }
        Map<String, Object> total = new LinkedHashMap<>();
        total.put("type", "TOTAL");
        total.put("table", table);
        Map<String, Object> comp = new LinkedHashMap<>();
        comp.put("code", code);
        comp.put("name", competitionName(code));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("competition", comp);
        out.put("calculated", true);
        out.put("standings", List.of(total));
        return Optional.of(Json.write(out));
    }

    /** GOAL API's own table for a competition (same shape as above), if one was saved. */
    private Optional<String> savedStandingsJson(String code) {
        List<Map<String, Object>> table = db.sql("SELECT s.*, t.name, t.short_name FROM standings s "
                + "LEFT JOIN teams t ON t.id = s.team_id WHERE s.competition = ? ORDER BY s.grp, s.position").params(Sql.values(code)).query(Sql.map(rs -> {
                    Map<String, Object> row = new LinkedHashMap<>();
                    Map<String, Object> team = new LinkedHashMap<>();
                    team.put("id", rs.getLong("team_id"));
                    String name = rs.getString("name");
                    team.put("name", name);
                    team.put("shortName", rs.getString("short_name") != null ? rs.getString("short_name") : name);
                    row.put("position", rs.getInt("position"));
                    row.put("team", team);
                    row.put("playedGames", rs.getInt("played"));
                    row.put("won", rs.getInt("won"));
                    row.put("draw", rs.getInt("draw"));
                    row.put("lost", rs.getInt("lost"));
                    row.put("points", rs.getInt("points"));
                    row.put("goalsFor", rs.getInt("goals_for"));
                    row.put("goalsAgainst", rs.getInt("goals_against"));
                    row.put("goalDifference", rs.getInt("goals_for") - rs.getInt("goals_against"));
                    return row;
                })).list();
        if (table.isEmpty()) {
            return Optional.empty();
        }
        Map<String, Object> total = new LinkedHashMap<>();
        total.put("type", "TOTAL");
        total.put("table", table);
        Map<String, Object> comp = new LinkedHashMap<>();
        comp.put("code", code);
        comp.put("name", competitionName(code));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("competition", comp);
        out.put("standings", List.of(total));
        return Optional.of(Json.write(out));
    }

    /** A scorer table saved before its update time was kept: to read once more (Refresh Matches). */
    public boolean scorersNeedReread(String code) {
        return store.refreshedAt("scorers/" + code).isPresent() && store.refreshedAt("scorers-read-v2/" + code).isEmpty();
    }

    /** {"competition":{...},"scorers":[...]} most goals first, if saved. */
    public Optional<String> scorersJson(String code) {
        if (store.refreshedAt("scorers/" + code).isEmpty()) {
            return Optional.empty();
        }
        List<Map<String, Object>> list = db.sql("SELECT s.*, p.name AS player, p.position, t.name AS team_name, "
                + "t.short_name AS team_short FROM scorers s JOIN players p ON p.id = s.player_id "
                + "LEFT JOIN teams t ON t.id = s.team_id WHERE s.competition = ? ORDER BY s.goals DESC, p.name").params(Sql.values(code)).query(Sql.map(rs -> {
                    Map<String, Object> s = new LinkedHashMap<>();
                    Map<String, Object> player = new LinkedHashMap<>();
                    player.put("id", rs.getLong("player_id"));   // our player id: the same in the squads
                    player.put("name", rs.getString("player"));
                    player.put("position", rs.getString("position"));   // null until the next Refresh Matches
                    s.put("player", player);
                    Map<String, Object> team = new LinkedHashMap<>();
                    team.put("id", Store.longOrNull(rs, "team_id"));
                    team.put("name", rs.getString("team_name"));
                    team.put("shortName", rs.getString("team_short"));
                    s.put("team", team);
                    s.put("goals", Store.longOrNull(rs, "goals"));
                    s.put("assists", Store.longOrNull(rs, "assists"));
                    s.put("penalties", Store.longOrNull(rs, "penalties"));
                    s.put("playedMatches", Store.longOrNull(rs, "games"));
                    return s;
                })).list();
        Map<String, Object> out = new LinkedHashMap<>();
        Map<String, Object> comp = new LinkedHashMap<>();
        comp.put("code", code);
        comp.put("name", competitionName(code));
        out.put("competition", comp);
        out.put("scorers", list);
        // when GOAL API last updated it (null: not said): a table from before this season is last season's (the page
        // then goes by the squads' own seasons)
        out.put("updatedAt", store.refreshedAt("scorers-updated/" + code).map(Instant::toString).orElse(null));
        return Optional.of(Json.write(out));
    }

    // ---------------------------------------------------------------- head to head

    /**
     * Saves head to head for a game ({"aggregates":{...},"matches":[...]}): the totals and the last few meetings,
     * each meeting's teams as this game's two teams (GOAL API names them its own way).
     */
    public void saveHeadToHead(long gameId, String apiJson) {
        Map<String, Object> body = Json.parse(apiJson);
        Map<String, Object> agg = Json.map(body.get("aggregates"));
        long[] teams = matchTeams(gameId).orElse(null);
        store.transaction(() -> {
            db.sql("DELETE FROM head_to_head_games WHERE game_id = ?").params(Sql.values(gameId)).update();
            db.sql("INSERT OR REPLACE INTO head_to_head (game_id, number_of_matches, total_goals, fetched_at) "
                    + "VALUES (?, ?, ?, ?)").params(Sql.values(gameId, whole(agg.get("numberOfMatches")), whole(agg.get("totalGoals")), Instant.now())).update();
            int position = 0;
            for (Map<String, Object> m : Json.maps(body.get("matches"))) {
                Long home = teams == null ? null : which(teams, shortName(Json.map(m.get("homeTeam"))));
                Long away = home == null ? null : home == teams[0] ? teams[1] : teams[0];
                if (home == null) {
                    continue;   // neither of the two teams by that name
                }
                Map<String, Object> ft = Json.map(Json.map(m.get("score")).get("fullTime"));
                db.sql("INSERT INTO head_to_head_games (game_id, position, played_at, competition_name, home_team_id, "
                        + "away_team_id, home_goals, away_goals) VALUES (?, ?, ?, ?, ?, ?, ?, ?)").params(Sql.values(gameId, position++,
                        Json.text(m.get("utcDate")), Json.text(Json.map(m.get("competition")).get("name")), home, away,
                        whole(ft.get("home")), whole(ft.get("away")))).update();
            }
        });
    }

    /** Which of a game's two teams a name is (the more alike), or null if it's like neither. */
    private Long which(long[] teams, String name) {
        int best = 0;
        Long out = null;
        for (long t : teams) {
            int score = Sql.first(db.sql("SELECT name, short_name, tla FROM teams WHERE id = ?").params(Sql.values(t)).query(Sql.map(rs -> Math.max(
                    Math.max(TeamNames.similar(name, rs.getString(1)),
                            TeamNames.similar(name, rs.getString(2))),
                    name != null && name.equalsIgnoreCase(rs.getString(3)) ? 3 : 0))).list()).orElse(0);
            if (score > best) {
                best = score;
                out = t;
            }
        }
        return out;
    }

    /** When head to head was last fetched for a game, if it has been. */
    public Optional<Instant> headToHeadSavedAt(long gameId) {
        return Sql.first(db.sql("SELECT fetched_at FROM head_to_head WHERE game_id = ?").params(Sql.values(gameId)).query(Sql.map(rs -> Store.instant(rs.getString(1)))).list());
    }

    /** {"aggregates":{numberOfMatches, totalGoals}, "matches":[...]} as the match page reads it, if saved. */
    public Optional<String> headToHeadJson(long gameId) {
        return Sql.first(db.sql("SELECT * FROM head_to_head WHERE game_id = ?").params(Sql.values(gameId)).query(Sql.map(rs -> {
            Map<String, Object> agg = new LinkedHashMap<>();
            agg.put("numberOfMatches", Store.longOrNull(rs, "number_of_matches"));
            agg.put("totalGoals", Store.longOrNull(rs, "total_goals"));
            return agg;
        })).list()).map(agg -> {
            List<Map<String, Object>> meetings = db.sql("SELECT m.*, COALESCE(h.short_name, h.name) AS home, "
                    + "COALESCE(a.short_name, a.name) AS away FROM head_to_head_games m LEFT JOIN teams h ON h.id = m.home_team_id "
                    + "LEFT JOIN teams a ON a.id = m.away_team_id WHERE m.game_id = ? ORDER BY m.position").params(Sql.values(gameId)).query(Sql.map(rs -> {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("utcDate", rs.getString("played_at"));
                m.put("status", "FINISHED");
                m.put("competition", nameOnly(rs.getString("competition_name")));
                Map<String, Object> home = nameOnly(rs.getString("home")), away = nameOnly(rs.getString("away"));
                home.put("id", Store.longOrNull(rs, "home_team_id"));
                away.put("id", Store.longOrNull(rs, "away_team_id"));
                m.put("homeTeam", home);
                m.put("awayTeam", away);
                m.put("score", Map.of("fullTime", goals(Store.longOrNull(rs, "home_goals"), Store.longOrNull(rs, "away_goals"))));
                return m;
            })).list();
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("aggregates", agg);
            out.put("matches", meetings);
            return Json.write(out);
        });
    }

    private static String shortName(Map<String, Object> team) {
        String s = Json.text(team.get("shortName"));
        return s != null ? s : Json.text(team.get("name"));
    }

    private static Map<String, Object> nameOnly(String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", name);
        return m;
    }

    /** The countries of a competition's teams (from its crest list), e.g. to find which leagues they play in. */
    public List<String> countries(String code) {
        return db.sql("SELECT DISTINCT t.country FROM teams t JOIN competition_teams c ON c.team_id = t.id "
                + "WHERE c.competition = ? AND t.country IS NOT NULL").params(Sql.values(code)).query(Sql.map(rs -> rs.getString(1))).list();
    }

    // ---------------------------------------------------------------- helpers

    private List<Map<String, Object>> matches(String where, Object... args) {
        return db.sql("SELECT m.*, c.name AS comp_name, c.type AS comp_type, "
                + "h.name AS h_name, h.short_name AS h_short, h.tla AS h_tla, h.crest AS h_crest, "
                + "a.name AS a_name, a.short_name AS a_short, a.tla AS a_tla, a.crest AS a_crest "
                + "FROM games m LEFT JOIN competitions c ON c.code = m.competition "
                + "LEFT JOIN teams h ON h.id = m.home_team_id LEFT JOIN teams a ON a.id = m.away_team_id " + where).params(Sql.values(args)).query(Sql.map(FootballRepository::match)).list();
    }

    private static Map<String, Object> match(ResultSet rs) throws SQLException {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", rs.getLong("id"));
        m.put("utcDate", rs.getString("kickoff_at"));
        m.put("status", rs.getString("status"));
        m.put("stage", rs.getString("stage"));
        m.put("group", rs.getString("grp"));
        m.put("matchday", Store.longOrNull(rs, "matchday"));
        Map<String, Object> comp = new LinkedHashMap<>();
        comp.put("code", rs.getString("competition"));
        comp.put("name", rs.getString("comp_name"));
        comp.put("type", rs.getString("comp_type"));
        m.put("competition", comp);
        m.put("homeTeam", side(rs, "home_team_id", "h_"));
        m.put("awayTeam", side(rs, "away_team_id", "a_"));
        Map<String, Object> score = new LinkedHashMap<>();
        score.put("fullTime", goals(Store.longOrNull(rs, "home_goals"), Store.longOrNull(rs, "away_goals")));
        score.put("halfTime", goals(Store.longOrNull(rs, "ht_home"), Store.longOrNull(rs, "ht_away")));
        m.put("score", score);
        return m;
    }

    private static Map<String, Object> side(ResultSet rs, String idColumn, String prefix) throws SQLException {
        Map<String, Object> t = new LinkedHashMap<>();
        t.put("id", Store.longOrNull(rs, idColumn));
        t.put("name", rs.getString(prefix + "name"));
        t.put("shortName", rs.getString(prefix + "short"));
        t.put("tla", rs.getString(prefix + "tla"));
        t.put("crest", rs.getString(prefix + "crest"));
        return t;
    }

    private static Map<String, Object> goals(Long home, Long away) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("home", home);
        g.put("away", away);
        return g;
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

    private String competitionName(String code) {
        return Sql.first(db.sql("SELECT COALESCE(name, code) FROM competitions WHERE code = ?").params(Sql.values(code)).query(Sql.map(rs -> rs.getString(1))).list())
                .orElse(code);
    }

    private static Long whole(Object o) {
        long n = Json.number(o);
        return o == null || n == -1 && !"-1".equals(String.valueOf(o)) ? null : n;
    }

    static String matchesName(String code, String status) {
        return "matches/" + code + "/" + status;
    }
}
