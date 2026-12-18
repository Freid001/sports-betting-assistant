package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.competition;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.data;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.first;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.goals;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.league;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.team;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.teamId;
import static io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalShapes.utc;
import static io.github.freid001.sportsbettingassistant.json.JsonMaps.whole;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalLong;
import java.util.Optional;
import java.util.TreeMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.steward.endpoint.ExpectedPages;
import io.github.clockworkcastle.steward.endpoint.LastPage;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;

/**
 * Stats from GOAL API (1,000 calls a day): teams and badges, results, fixtures, league tables, top scorers, squads
 * and head to head. Each answer is turned into the shapes FootballTables saves (the ones football-data.org used),
 * so the tables and the pages work as before.
 * <p>
 * Team ids are GOAL API's numeric team ids ("apiId", also the number in each badge's file name, e.g.
 * 3085_fulham.jpg), so results, tables, squads and head to head all agree. GOAL API's own team ids (e.g.
 * "cmr7hvaw63yv...") are kept in goal_teams, for the calls that need them (squads, head to head).
 */
@Service
public class GoalStats {
    private static final Logger log = LoggerFactory.getLogger(GoalStats.class);

    static final int PAGE = 100;        // GOAL API's largest page
    private final Map<String, String> seasons = new java.util.concurrent.ConcurrentHashMap<>();       // a results run's season label
    private final Map<String, Boolean> resultsDone = new java.util.concurrent.ConcurrentHashMap<>(); // its last page's verdict
    public static final int MAX_PAGES = 5;     // a season's results: 2-4 pages for most leagues
    static final int H2H_SHOWN = 6;     // meetings kept for the Head to Head card
    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final GoalApiClient api;
    private final FootballRepository tables;
    private final Store store;
    private final GoalPlayers players;   // squads and players found by name

    public GoalStats(GoalApiClient api, FootballRepository tables, Store store) {
        this.api = api;
        this.tables = tables;
        this.store = store;
        this.players = new GoalPlayers(this::get, tables);
    }

    /** Finished, for results: full time, after extra time or after penalties (90-minute score saved). */
    static boolean finished(String status) {
        return GoalShapes.finished(status);
    }

    public boolean configured() {
        return api.configured();
    }

    // ---------------------------------------------------------------- calls (each saves what it gets)

    /** A competition's teams, with badges and countries (1 call). */
    public void saveTeams(String code) {
        saveTeams(code, GoalCalls.teams(api, code));
    }

    /** Saves a competition's teams from GOAL API's answer (GoalEndpoints.teams' @SaveWith). */
    public void saveTeams(String code, Map<String, Object> body) {
        List<Map<String, Object>> teams = new ArrayList<>();
        for (Map<String, Object> t : data(body)) {
            String badge = JsonMaps.text(t.get("badge")), name = JsonMaps.text(t.get("name"));
            Long id = teamId(t.get("apiId"), badge);
            if (id == null || name == null) {
                continue;
            }
            String goalId = JsonMaps.text(t.get("id"));
            if (goalId != null) {
                tables.saveGoalId(goalId, id);
            }
            teams.add(team(id, name, badge, JsonMaps.text(t.get("country"))));
        }
        tables.saveTeams(code, JsonMaps.write(Map.of("competition", competition(code), "teams", teams)));
    }

    /** This season starts on 1 July (European football): July 2026 to June 2027 is "2026/2027". */
    public static Instant seasonStart(LocalDate today) {
        int year = today.getMonthValue() >= 7 ? today.getYear() : today.getYear() - 1;
        return LocalDate.of(year, 7, 1).atStartOfDay(UK).toInstant();
    }

    /**
     * This season's results, newest first (1 call per 100 games). A game is this season's if GOAL API labels it so or
     * it kicked off since 1 July (it labels some early-season games with last season). Stops at last season, or, once
     * the whole season has been saved, at a game already saved as finished: everything older is saved already (saving
     * adds, it doesn't delete), so a normal refresh is 1 call. Returns the calls made.
     */
    public void saveResultsPage(String code, int page, Map<String, Object> body) {
        Instant start = seasonStart(LocalDate.now(UK));
        String full = "results-full/" + code + "/" + LocalDate.ofInstant(start, UK);   // whole season saved once
        boolean saved = store.refreshedAt(full).isPresent();
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> list = data(body);
        if (page == 1) {
            seasons.remove(code);
        }
        boolean older = false;
        int kept = 0, known = 0;
        for (Map<String, Object> m : list) {
            String year = JsonMaps.text(m.get("leagueYear")), when = utc(m), status = JsonMaps.text(m.get("matchStatus"));
            if (year != null) {
                seasons.putIfAbsent(code, year);
            }
            String season = seasons.get(code);
            boolean thisSeason = (season != null && season.equals(year)) || (when != null && !Instant.parse(when).isBefore(start));
            if (!thisSeason) {
                older = true;   // last season: not used for this season's form and goals
            } else if (finished(status)) {
                rows.add(m);
                kept++;
                Long apiId = whole(m.get("apiId"));
                if (apiId != null && tables.savedFinished(apiId)) {
                    known++;
                }
            }
        }
        boolean last = list.size() < PAGE || "false".equals(String.valueOf(JsonMaps.map(body.get("pagination")).get("hasMore")));
        log.info("Results {} page {}: {} games, {} this season ({} already saved){}", code, page, list.size(), kept, known,
                older ? ": last season reached" : saved && known > 0 ? ": reached saved games" : last ? ": last page" : "");
        if (older || last) {
            store.markRefreshed(full, Instant.now());
        }
        resultsDone.put(code, older || last || saved && known > 0);
        tables.saveMatches(code, "FINISHED", matchesJson(code, rows, "FINISHED"));
    }

    /** Whether the results page just saved was the last one wanted (GoalEndpoints.results' @Pages until). */
    public boolean lastResultsPage(String code) {
        return resultsDone.getOrDefault(code, true);
    }

    /** GoalEndpoints.results' @Pages until: the page just saved was the last one wanted. */
    public record ResultsDone(GoalStats stats) implements LastPage<Map<String, Object>, ResultsDone.League> {
        public record League(String league) {
        }

        public boolean last(Map<String, Object> page, League call) { return stats.lastResultsPage(call.league()); }
    }

    /** This season's results saved in full once (after that a refresh reads only the newest page). */
    public boolean seasonSaved(String code) {
        Instant start = seasonStart(LocalDate.now(UK));
        return store.refreshedAt("results-full/" + code + "/" + LocalDate.ofInstant(start, UK)).isPresent();
    }

    /**
     * GoalEndpoints.results' @Pages expect: a season saved in full needs only the newest page (1 call); before that,
     * not known (Steward counts up to MAX_PAGES).
     */
    public record ResultsPages(GoalStats stats) implements ExpectedPages<ResultsDone.League> {
        public OptionalLong pages(ResultsDone.League call) {
            return stats.seasonSaved(call.league()) ? OptionalLong.of(1) : OptionalLong.empty();
        }
    }

    /** GOAL API calls left today, as its last answer said (-1: not known yet). */
    public long remaining() {
        return api.remaining();
    }

    /** How far back a history fetch reads, at most (100 games a page: a season of League One is about 6). */
    public static final int HISTORY_PAGES = 15;

    /** Last season's start: 1 July a year before this season's (spec 001). */
    public static Instant lastSeasonStart(LocalDate today) {
        return seasonStart(today.minusYears(1));
    }

    /** The refresh name a league's history is marked under once it's complete (per last season). */
    public static String historyName(String code, LocalDate today) {
        return "history/" + code + "/" + LocalDate.ofInstant(lastSeasonStart(today), UK);
    }

    /** How many pages each league's history fetch read in its last run (for Refresh Matches' progress). */
    private final Map<String, Integer> historyPagesRead = new java.util.concurrent.ConcurrentHashMap<>();
    /** Whether the history page just saved was the last one wanted, per league (GoalEndpoints.history's @Pages until). */
    private final Map<String, Boolean> historyDone = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * One page of a league's history (GoalEndpoints.history's save): last season's results and any of this season's,
     * newest first, 100 games a page; every finished game since last season's start saved (adding, never deleting). The
     * last page wanted reaches an older game, or is GOAL API's last.
     */
    public void saveHistoryPage(String code, int page, Map<String, Object> body) {
        Instant from = lastSeasonStart(LocalDate.now(UK));
        List<Map<String, Object>> rows = new ArrayList<>();
        List<Map<String, Object>> list = data(body);
        boolean older = false;
        for (Map<String, Object> m : list) {
            String when = utc(m);
            if (when == null) {
                continue;
            }
            if (Instant.parse(when).isBefore(from)) {
                older = true;   // before last season: not kept
            } else if (finished(JsonMaps.text(m.get("matchStatus")))) {
                rows.add(m);
            }
        }
        boolean last = list.size() < PAGE || "false".equals(String.valueOf(JsonMaps.map(body.get("pagination")).get("hasMore")));
        log.info("History {} page {}: {} games, {} kept{}", code, page, list.size(), rows.size(),
                older ? ": reached the season before last" : last ? ": last page" : "");
        historyPagesRead.put(code, page);
        historyDone.put(code, older || last);
        if (!rows.isEmpty()) {
            tables.saveMatches(code, "FINISHED", matchesJson(code, rows, "FINISHED"));
        }
    }

    /** How many pages the league's last history run read (0: none). */
    public int historyPagesRead(String code) {
        return historyPagesRead.getOrDefault(code, 0);
    }

    /** GoalEndpoints.history's @Pages until: the page just saved was the last one wanted. */
    public record HistoryDone(GoalStats stats) implements LastPage<Map<String, Object>, HistoryDone.League> {
        public record League(String league) {
        }

        public boolean last(Map<String, Object> page, League call) { return stats.historyDone.getOrDefault(call.league(), true); }
    }

    /**
     * GoalEndpoints.history's @Pages expect: this season's games so far plus last season's, 100 a page, plus the page
     * that reaches the season before (at most HISTORY_PAGES).
     */
    public record HistoryPages(FootballRepository tables) implements ExpectedPages<HistoryDone.League> {
        public OptionalLong pages(HistoryDone.League call) {
            long games = tables.finishedSince(call.league(), seasonStart(LocalDate.now(UK)).toString())
                    + io.github.freid001.sportsbettingassistant.model.Competitions.seasonGames(call.league());
            return OptionalLong.of(Math.min(HISTORY_PAGES, games / PAGE + 1));
        }
    }

    /** The next 30 days' fixtures (1 call). Returns how many there are. */
    public int saveFixtures(String code) {
        return saveFixtures(code, GoalCalls.fixtures(api, code));
    }

    /** Saves a competition's fixtures from GOAL API's answer (GoalEndpoints.fixtures' @SaveWith): those not yet finished. */
    public int saveFixtures(String code, Map<String, Object> body) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> m : data(body)) {
            if (!"FINISHED".equalsIgnoreCase(JsonMaps.text(m.get("matchStatus")))) {
                rows.add(m);
            }
        }
        tables.saveMatches(code, "SCHEDULED", matchesJson(code, rows, "SCHEDULED"));
        return rows.size();
    }

    /** The league table, with every game this season (1 call). Nothing is saved if GOAL API has no table. */
    public void saveStandings(String code, Map<String, Object> body) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> r : data(body)) {
            Long teamId = tables.teamIdForGoal(JsonMaps.text(r.get("teamId"))).orElse(null);
            String name = JsonMaps.text(r.get("teamName"));
            if (teamId == null && name != null) {
                teamId = tables.teamByName(code, name).map(t -> (Long) t.get("id")).orElse(null);
            }
            if (teamId == null) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("teamId", teamId);
            row.put("teamName", name);
            row.put("position", whole(r.get("overallLeaguePosition")));
            row.put("played", whole(r.get("overallLeaguePlayed")));
            row.put("won", whole(r.get("overallLeagueW")));
            row.put("draw", whole(r.get("overallLeagueD")));
            row.put("lost", whole(r.get("overallLeagueL")));
            row.put("goalsFor", whole(r.get("overallLeagueGF")));
            row.put("goalsAgainst", whole(r.get("overallLeagueGA")));
            row.put("points", whole(r.get("overallLeaguePTS")));
            row.put("group", JsonMaps.text(r.get("leagueRound")));
            rows.add(row);
        }
        if (!rows.isEmpty()) {
            tables.saveStandings(code, rows);
        }
    }

    /** Top scorers (1 call). GOAL API names each scorer's team, so it's matched to the competition's teams by name. */
    public void saveScorers(String code, Map<String, Object> body) {
        List<Map<String, Object>> scorers = new ArrayList<>();
        // when GOAL API last updated the table (it has no season of its own: an old one is last season's)
        // (metadata.lastUpdated; else the latest of its rows' updatedAt)
        String updated = JsonMaps.text(JsonMaps.map(body.get("metadata")).get("lastUpdated"));
        boolean fromRows = updated == null;
        for (Map<String, Object> s : data(body)) {
            String rowUpdated = JsonMaps.text(s.get("updatedAt"));
            if (fromRows && rowUpdated != null && (updated == null || rowUpdated.compareTo(updated) > 0)) {
                updated = rowUpdated;
            }
            Long playerId = whole(s.get("playerKey"));
            String name = JsonMaps.text(s.get("playerName"));
            if (playerId == null || name == null) {
                continue;
            }
            Map<String, Object> player = new LinkedHashMap<>();
            player.put("id", playerId);
            player.put("name", name);
            Map<String, Object> team = new LinkedHashMap<>();
            String teamName = JsonMaps.text(s.get("teamName"));
            Optional<Map<String, Object>> known = teamName == null ? Optional.empty() : tables.teamByName(code, teamName);
            team.put("id", known.map(t -> t.get("id")).orElse(null));
            team.put("name", known.map(t -> t.get("name")).orElse(teamName));
            team.put("shortName", known.map(t -> t.get("shortName")).orElse(teamName));
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("player", player);
            row.put("team", team);
            row.put("goals", whole(s.get("goals")));
            row.put("assists", whole(s.get("assists")));
            row.put("penalties", whole(s.get("penaltyGoals")));
            scorers.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("competition", competition(code));
        out.put("scorers", scorers);
        out.put("updatedAt", updated);
        tables.saveScorers(code, JsonMaps.write(out));
    }

    /**
     * A top scorer missing from his club's squad (GOAL API files some players under another team, e.g. Cole Palmer
     * under England): finds him by name (1 call) and adds his position, games, goals and shots to the club's squad.
     * Prefers a result at that club; else the one with that exact name, but then only who he is (position, photo,
     * age), not that team's numbers. True if he was found.
     */
    public boolean findPlayer(long teamId, String teamName, String name) {
        return findPlayer(teamId, teamName, name, null);
    }

    /**
     * The same, but with GOAL API's player id for him (apiId: the scorer table's playerKey): of the search's results,
     * only the one with that id is him (never another with his name or initial); none: nobody.
     */
    public boolean findPlayer(long teamId, String teamName, String name, String apiId) {
        return players.findPlayer(teamId, teamName, name, apiId);
    }

    /**
     * A team's squad: every player, his position and his season so far (games, goals, shots) (1 call). False if we
     * don't know the team's GOAL API id.
     */
    public boolean saveSquad(long teamId, Map<String, Object> body) {
        return players.saveSquad(teamId, body);
    }

    /**
     * Same player name, plain (see FootballTables.plainName): exactly, or an initial for the first name ("z. tripic" and
     * "zan tripic", "z tripic" either way round).
     */
    public static boolean sameName(String a, String b) {
        if (a.equals(b)) {
            return true;
        }
        String[] x = a.split(" "), y = b.split(" ");
        if (x.length < 2 || y.length < 2) {
            return false;
        }
        String restX = a.substring(a.indexOf(' ') + 1), restY = b.substring(b.indexOf(' ') + 1);
        boolean initialX = x[0].matches("[a-z]\\.?"), initialY = y[0].matches("[a-z]\\.?");
        return restX.equals(restY) && (initialX || initialY) && x[0].charAt(0) == y[0].charAt(0);
    }

    /**
     * GOAL API's path for a saved fixture's two teams' previous meetings (GoalEndpoints.headToHead), or empty if the
     * fixture or a team's GOAL API id isn't known.
     */
    public Optional<String> headToHeadPath(long fixtureId) {
        Optional<long[]> teams = tables.matchTeams(fixtureId);
        if (teams.isEmpty()) {
            return Optional.empty();
        }
        Optional<String> a = tables.goalId(teams.get()[0]), b = tables.goalId(teams.get()[1]);
        return a.isEmpty() || b.isEmpty() ? Optional.empty() : Optional.of("/h2h/" + a.get() + "/" + b.get() + "/direct");
    }

    /** Saves the two teams' previous meetings from GOAL API's answer (GoalEndpoints.headToHead's save). */
    public void saveHeadToHead(long fixtureId, Map<String, Object> body) {
        List<Map<String, Object>> past = new ArrayList<>();
        long goals = 0;
        for (Map<String, Object> m : JsonMaps.maps(JsonMaps.map(body.get("data")).get("matches"))) {
            Long hg = whole(m.get("match_hometeam_score")), ag = whole(m.get("match_awayteam_score"));
            String date = JsonMaps.text(m.get("match_date"));
            if (hg == null || ag == null || date == null || !"Finished".equalsIgnoreCase(JsonMaps.text(m.get("match_status")))) {
                continue;
            }
            goals += hg + ag;
            String time = JsonMaps.text(m.get("match_time"));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("utcDate", date + "T" + (time != null && time.matches("\\d{2}:\\d{2}") ? time : "00:00") + ":00Z");
            out.put("status", "FINISHED");
            out.put("competition", Map.of("name", String.valueOf(JsonMaps.text(m.get("league_name")))));
            out.put("homeTeam", Map.of("name", String.valueOf(JsonMaps.text(m.get("match_hometeam_name")))));
            out.put("awayTeam", Map.of("name", String.valueOf(JsonMaps.text(m.get("match_awayteam_name")))));
            out.put("score", Map.of("fullTime", goals(hg, ag)));
            past.add(out);
        }
        past.sort(Comparator.comparing((Map<String, Object> m) -> String.valueOf(m.get("utcDate"))).reversed());
        Map<String, Object> agg = new LinkedHashMap<>();
        agg.put("numberOfMatches", past.size());
        agg.put("totalGoals", goals);
        tables.saveHeadToHead(fixtureId, JsonMaps.write(Map.of("aggregates", agg,
                "matches", past.subList(0, Math.min(H2H_SHOWN, past.size())))));
    }

    // ---------------------------------------------------------------- converting GOAL API's answers

    /** {"competition":{...},"matches":[...]} in the shape FootballTables.saveMatches reads. */
    public String matchesJson(String code, List<Map<String, Object>> rows, String status) {
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> m : rows) {
            Long id = whole(m.get("apiId"));
            Map<String, Object> home = side(m, "home"), away = side(m, "away");
            String utc = utc(m);
            if (id == null || home == null || away == null || utc == null) {
                continue;
            }
            Map<String, Object> score = new LinkedHashMap<>();
            score.put("fullTime", goals(first(m, "homeTeamFtScore", "homeTeamScore"), first(m, "awayTeamFtScore", "awayTeamScore")));
            score.put("halfTime", goals(whole(m.get("homeTeamHalftimeScore")), whole(m.get("awayTeamHalftimeScore"))));
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", id);
            out.put("goalId", JsonMaps.text(m.get("id")));   // GOAL API's fixture id (its live calls use it)
            out.put("utcDate", utc);
            out.put("status", status);
            out.put("matchday", whole(m.get("matchRound")));
            out.put("homeTeam", home);
            out.put("awayTeam", away);
            out.put("score", "FINISHED".equals(status) ? score : Map.of());
            matches.add(out);
        }
        return JsonMaps.write(Map.of("competition", competition(code), "matches", matches));
    }

    /** One side of a fixture as a team: our id (from its GOAL API id, else its badge), names and badge. */
    private Map<String, Object> side(Map<String, Object> m, String side) {
        String badge = JsonMaps.text(m.get("home".equals(side) ? "teamHomeBadge" : "teamAwayBadge"));
        String name = JsonMaps.text(m.get(side + "TeamName"));
        Long id = tables.teamIdForGoal(JsonMaps.text(m.get(side + "TeamId"))).orElseGet(() -> teamId(null, badge));
        return id == null || name == null ? null : team(id, name, badge, null);
    }

    private Map<String, Object> get(String path, Map<String, String> params) {
        return api.getJson(path, params);   // Steward counts it (the client is guarded)
    }

}
