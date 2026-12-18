package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.PlayerRepository;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.StatsJson;

/** GOAL API's answers turned into the tables' shapes: teams, results, fixtures, tables, scorers, squads, head to head. */
public class GoalStatsTest {

    public static final String PL = "/leagues/" + Competitions.GOAL_LEAGUES.get("PL");

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    FootballRepository tables;
    GoalStats goal;
    io.github.clockworkcastle.steward.StewardEndpoints endpoints;   // the calls as the app makes them: GoalEndpoints

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        GoalApiClient client = new GoalApiClient("k", api.url());
        goal = new GoalStats(client, tables, store);
        var steward = new io.github.clockworkcastle.steward.Steward(java.util.List.of(new GoalApiAllowance()),
                new io.github.clockworkcastle.steward.MemoryAllowanceStore());
        steward.said(GoalApiAllowance.NAME, 1000L, 1000L, null);   // the API's count is known: optional History may run
        var lists = new io.github.freid001.sportsbettingassistant.service.RefreshLists(null, tables,
                new io.github.freid001.sportsbettingassistant.config.StatsProperties(true, false, null));
        endpoints = io.github.freid001.sportsbettingassistant.support.GoalRefresh.endpoints(steward, client, goal, lists, tables, store);
    }

    /** A competition's results through its endpoint, as a refresh fetches them: how many pages (calls) it took. */
    int results(String code) {
        int before = api.total();
        endpoints.calls(GoalEndpoints::results).fetch(new Object[] {code, 1});
        return api.total() - before;
    }

    void table(String code) { endpoints.calls(GoalEndpoints::table).fetch(new Object[] {code}); }

    void scorers(String code) { endpoints.calls(GoalEndpoints::scorers).fetch(new Object[] {code}); }

    /** A team's squad through its endpoint: false if GOAL API doesn't know the team (no call). */
    boolean squad(long team) {
        try {
            endpoints.calls(GoalEndpoints::squad).fetch(new Object[] {team});
            return true;
        } catch (IllegalStateException unknown) {
            return false;
        }
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    public static String team(String goalId, long apiId, String name, String slug, String country) {
        return "{\"id\":\"" + goalId + "\",\"apiId\":\"" + apiId + "\",\"name\":\"" + name + "\",\"badge\":\"https://b/" + apiId
                + "_" + slug + ".jpg\",\"country\":\"" + country + "\",\"venueName\":\"Somewhere\"}";
    }

    /** A GOAL API fixture or result. */
    public static String game(long id, String year, String status, String home, long homeId, String away, long awayId,
                       String kickoff, String ft, String ht) {
        String[] f = ft == null ? new String[] {null, null} : ft.split("-"), h = ht == null ? new String[] {null, null} : ht.split("-");
        return "{\"apiId\":\"" + id + "\",\"leagueYear\":\"" + year + "\",\"matchStatus\":\"" + status + "\",\"matchRound\":\"7\","
                + "\"kickoffUtc\":\"" + kickoff + "\",\"homeTeamId\":\"g" + homeId + "\",\"awayTeamId\":\"g" + awayId + "\","
                + "\"homeTeamName\":\"" + home + "\",\"awayTeamName\":\"" + away + "\","
                + "\"teamHomeBadge\":\"https://b/" + homeId + "_" + slug(home) + ".jpg\",\"teamAwayBadge\":\"https://b/" + awayId + "_" + slug(away) + ".jpg\","
                + "\"homeTeamFtScore\":" + q(f[0]) + ",\"awayTeamFtScore\":" + q(f[1]) + ","
                + "\"homeTeamHalftimeScore\":" + q(h[0]) + ",\"awayTeamHalftimeScore\":" + q(h[1]) + "}";
    }

    /** "Club 1" -> "club-1", as in GOAL API's badge file names. */
    private static String slug(String name) {
        return name.toLowerCase().replace(' ', '-');
    }

    private static String q(String s) {
        return s == null ? "null" : "\"" + s + "\"";
    }

    private void plTeams() {
        api.answer(PL + "/teams", 200, "{\"data\":[" + team("g3086", 3086, "Brentford", "brentford", "England") + ","
                + team("g3073", 3073, "Everton", "everton", "England") + ","
                + team("g102", 102, "Manchester Utd", "manchester-united", "England") + "]}");
        goal.saveTeams("PL");
    }

    @Test
    void teamsGetGoalApisNumericIdsFullNamesFromTheirBadgesAndCountries() {
        plTeams();
        String json = StatsJson.teamsJson(tables, "PL").orElseThrow();
        assertThat(json).contains("\"id\":102,\"name\":\"Manchester United\",\"shortName\":\"Manchester Utd\"")
                .contains("\"crest\":\"https://b/3086_brentford.jpg\"").contains("\"area\":{\"name\":\"England\"}")
                .doesNotContain("Somewhere");
        assertThat(tables.goalId(3086)).contains("g3086");
        assertThat(tables.teamIdForGoal("g102")).contains(102L);
        assertThat(tables.countries("PL")).containsExactly("England");
    }

    @Test
    void resultsAreThisSeasonsOnlyWithFullAndHalfTimeScores() {
        plTeams();
        api.answer(PL + "/results", 200, "{\"data\":["
                + game(812752, "2026/2027", "FINISHED", "Brentford", 3086, "Everton", 3073, "2026-11-23T20:00:00.000Z", "4-0", "2-0") + ","
                + game(812700, "2026/2027", "POSTPONED", "Everton", 3073, "Brentford", 3086, "2026-11-01T15:00:00.000Z", null, null) + ","
                + game(619746, "2025/2026", "FINISHED", "Everton", 3073, "Brentford", 3086, "2026-03-05T20:00:00.000Z", "1-3", "1-3")
                + "],\"pagination\":{\"hasMore\":true}}");

        assertThat(results("PL")).isEqualTo(1);   // last season reached: no second page
        String json = StatsJson.teamResults(tables, 3086).orElseThrow();
        assertThat(json).contains("\"id\":" + gameId(812752)).contains("\"utcDate\":\"2026-11-23T20:00:00Z\"")
                .contains("\"score\":{\"fullTime\":{\"home\":4,\"away\":0},\"halfTime\":{\"home\":2,\"away\":0}}")
                .contains("\"homeTeam\":{\"id\":3086,\"name\":\"Brentford\"")
                .contains("\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\",\"type\":\"LEAGUE\"}")
                .doesNotContain("619746").doesNotContain("812700");
        assertThat(api.last().query()).contains("limit=100").contains("offset=0");
    }

    @Test
    void earlySeasonGamesLabelledLastSeasonAreKeptByDateAndExtraTimeCountsAsFinished() {
        plTeams();
        // GOAL API labels some of this season's August games "2025/2026": kept by date (since 1 July);
        // a game after extra time is finished too; a real last-season game (May) ends the season
        api.answer(PL + "/results", 200, "{\"data\":["
                + game(900001, "2026/2027", "FINISHED", "Brentford", 3086, "Everton", 3073, "2026-11-23T20:00:00.000Z", "1-0", "0-0") + ","
                + game(900002, "2026/2027", "AFTER_ET", "Everton", 3073, "Brentford", 3086, "2026-10-01T19:00:00.000Z", "2-2", "1-1") + ","
                + game(900003, "2025/2026", "FINISHED", "Everton", 3073, "Brentford", 3086, "2026-08-23T15:00:00.000Z", "0-1", "0-0") + ","
                + game(900004, "2025/2026", "FINISHED", "Brentford", 3086, "Everton", 3073, "2026-05-24T15:00:00.000Z", "3-3", "1-1")
                + "],\"pagination\":{\"hasMore\":true}}");
        assertThat(results("PL")).isEqualTo(1);
        String json = StatsJson.teamResults(tables, 3086).orElseThrow();
        assertThat(json).contains("\"id\":" + gameId(900001)).contains("\"id\":" + gameId(900002)).contains("\"id\":" + gameId(900003));
        assertThat(new GameRepository(store).game(GameRepository.GOAL_NUMBER, "900004")).isEmpty();
    }

    @Test
    void theSeasonStartsOnTheFirstOfJuly() {
        ZoneId uk = ZoneId.of("Europe/London");
        assertThat(GoalStats.seasonStart(LocalDate.of(2026, 11, 28)))
                .isEqualTo(LocalDate.of(2026, 7, 1).atStartOfDay(uk).toInstant());
        assertThat(GoalStats.seasonStart(LocalDate.of(2027, 6, 30)))
                .as("still last season's").isEqualTo(LocalDate.of(2026, 7, 1).atStartOfDay(uk).toInstant());
        assertThat(GoalStats.seasonStart(LocalDate.of(2027, 7, 1)))
                .isEqualTo(LocalDate.of(2027, 7, 1).atStartOfDay(uk).toInstant());
        assertThat(GoalStats.finished("FINISHED")).isTrue();
        assertThat(GoalStats.finished("after_et")).isTrue();
        assertThat(GoalStats.finished("AFTER_PEN")).isTrue();
        assertThat(GoalStats.finished("POSTPONED")).isFalse();
        assertThat(GoalStats.finished(null)).isFalse();
    }

    @Test
    void gamesSavedBeforeTheWholeSeasonWasReadDontStopIt() {
        // the newest page's games are saved already (e.g. by an older version), but the whole season was never read:
        // it carries on to the next page, then remembers the season is complete
        StringBuilder page = new StringBuilder("{\"data\":[");
        for (int i = 0; i < GoalStats.PAGE; i++) {
            page.append(i > 0 ? "," : "").append(game(2000 + i, "2026/2027", "FINISHED", "A", 1, "B", 2, "2026-11-01T15:00:00Z", "1-0", "0-0"));
        }
        page.append("],\"pagination\":{\"hasMore\":true}}");
        api.answer(PL + "/results", 200, page.toString());
        api.answer(PL + "/results", 200, "{\"data\":[],\"pagination\":{\"hasMore\":false}}");
        assertThat(results("PL")).isEqualTo(2);
        Db.update(store, "DELETE FROM refreshes WHERE name LIKE 'results-full/%'");   // as before the marker existed

        api.answer(PL + "/results", 200, page.toString());
        api.answer(PL + "/results", 200, "{\"data\":[],\"pagination\":{\"hasMore\":false}}");
        assertThat(results("PL")).as("all saved, but not marked complete: reads on").isEqualTo(2);
        api.answer(PL + "/results", 200, page.toString());
        assertThat(results("PL")).as("now complete: the newest page is enough").isEqualTo(1);
    }

    @Test
    void aLongSeasonIsReadAPageAtATime() {
        StringBuilder page = new StringBuilder("{\"data\":[");
        for (int i = 0; i < GoalStats.PAGE; i++) {
            page.append(i > 0 ? "," : "").append(game(1000 + i, "2026/2027", "FINISHED", "A", 1, "B", 2, "2026-11-01T15:00:00Z", "1-0", "0-0"));
        }
        api.answer(PL + "/results", 200, page.append("],\"pagination\":{\"hasMore\":true}}").toString());
        api.answer(PL + "/results", 200, "{\"data\":[" + game(5, "2026/2027", "FINISHED", "A", 1, "B", 2, "2026-08-21T19:00:00Z", "0-2", "0-1")
                + "],\"pagination\":{\"hasMore\":false}}");
        assertThat(results("PL")).isEqualTo(2);
        assertThat(Db.first(store, "SELECT COUNT(*) FROM games", rs -> rs.getInt(1))).contains(101);   // both pages: 100 + 1
        assertThat(StatsJson.teamResults(tables, 1).orElseThrow()).contains("\"utcDate\":\"2026-11-01T15:00:00Z\"");   // the newest 30
        assertThat(Db.first(store, "SELECT kickoff_at FROM games WHERE id = ?", rs -> rs.getString(1), gameId(5))).contains("2026-08-21T19:00:00Z");
        assertThat(api.last().query()).contains("offset=100");

        // the next refresh: the newest page reaches games already saved, so the rest isn't downloaded again
        api.answer(PL + "/results", 200, page.toString());
        assertThat(results("PL")).isEqualTo(1);
        assertThat(api.last().query()).contains("offset=0");
        assertThat(Db.first(store, "SELECT COUNT(*) FROM games", rs -> rs.getInt(1))).contains(101);   // the older game kept
    }

    /** Our id for the game GOAL API numbers apiId (games have ids of their own). */
    private long gameId(long apiId) {
        return new GameRepository(store).game(GameRepository.GOAL_NUMBER, String.valueOf(apiId)).orElseThrow();
    }

    @Test
    void fixturesAreSavedAsScheduledAndUnknownTeamsGetTheirBadgesNumber() {
        api.answer(PL + "/fixtures", 200, "{\"data\":["
                + game(900, "2026/2027", "SCHEDULED", "Doncaster", 3082, "Huddersfield", 3101, "2026-11-28T15:00:00.000Z", null, null) + "]}");
        goal.saveFixtures("PL");
        assertThat(StatsJson.matchesJson(tables, "PL", "SCHEDULED").orElseThrow()).contains("\"id\":" + gameId(900)).contains("\"status\":\"SCHEDULED\"")
                .contains("\"homeTeam\":{\"id\":3082,\"name\":\"Doncaster\"");
        assertThat(tables.matchTeams(gameId(900)).orElseThrow()).containsExactly(3082, 3101);
        assertThat(api.last().query()).contains("from=").contains("to=");
    }

    @Test
    void theLeagueTableIsGoalApisOwn() {
        plTeams();
        api.answer(PL + "/standings", 200, "{\"data\":[{\"teamId\":\"g3086\",\"teamName\":\"Brentford\",\"overallLeaguePosition\":\"6\","
                + "\"overallLeaguePlayed\":\"11\",\"overallLeagueW\":\"5\",\"overallLeagueD\":\"2\",\"overallLeagueL\":\"4\","
                + "\"overallLeagueGF\":\"20\",\"overallLeagueGA\":\"11\",\"overallLeaguePTS\":\"17\"},"
                + "{\"teamId\":\"unknown\",\"teamName\":\"Nobody FC\",\"overallLeaguePosition\":\"20\"}]}");
        table("PL");
        String json = StatsJson.standingsJson(tables, "PL").orElseThrow();
        assertThat(json).contains("\"position\":6,\"team\":{\"id\":3086,\"name\":\"Brentford\",\"shortName\":\"Brentford\"}")
                .contains("\"playedGames\":11").contains("\"points\":17").contains("\"goalDifference\":9")
                .doesNotContain("Nobody");
    }

    @Test
    void topScorersAreMatchedToTheirTeamByName() {
        plTeams();
        api.answer(PL + "/top-scorers", 200, "{\"data\":[{\"playerKey\":\"659972248\",\"playerName\":\"Bryan Mbeumo\","
                + "\"teamName\":\"Manchester Utd\",\"goals\":\"9\",\"assists\":\"2\",\"penaltyGoals\":\"1\"},"
                + "{\"playerKey\":\"1\",\"playerName\":\"Someone\",\"teamName\":\"Elsewhere\",\"goals\":\"3\"}]}");
        scorers("PL");
        assertThat(StatsJson.scorersJson(tables, "PL").orElseThrow())
                .contains("\"player\":{\"id\":" + new PlayerRepository(store).player(PlayerRepository.GOAL_SCORER, "659972248").orElseThrow()
                        + ",\"name\":\"Bryan Mbeumo\"")   // our id for him (GOAL API's scorer id is kept in player_sources)
                .contains("\"team\":{\"id\":102,\"name\":\"Manchester United\",\"shortName\":\"Manchester Utd\"}")
                .contains("\"goals\":9").contains("\"assists\":2").contains("\"penalties\":1")
                .contains("\"name\":\"Someone\"");
    }

    @Test
    void aScorerTableKeepsWhenGoalApiLastUpdatedItAnOldOneIsLastSeasons() {
        plTeams();
        api.answer(PL + "/top-scorers", 200, "{\"metadata\":{\"lastUpdated\":\"2026-05-04T18:00:00Z\"},\"data\":[{\"playerKey\":\"7\","
                + "\"playerName\":\"Bryan Mbeumo\",\"teamName\":\"Manchester Utd\",\"goals\":\"9\"}]}");
        scorers("PL");
        assertThat(StatsJson.scorersJson(tables, "PL").orElseThrow()).contains("\"updatedAt\":\"2026-05-04T18:00:00Z\"");
        // no metadata: its rows' latest, in GOAL API's other way of writing a time
        api.answer(PL + "/top-scorers", 200, "{\"data\":[{\"playerKey\":\"7\",\"playerName\":\"Bryan Mbeumo\",\"teamName\":\"Manchester Utd\","
                + "\"goals\":\"9\",\"updatedAt\":\"2026-11-30 09:12:00\"},{\"playerKey\":\"8\",\"playerName\":\"Someone\",\"goals\":\"3\","
                + "\"updatedAt\":\"2026-11-02 10:00:00\"}]}");
        scorers("PL");
        assertThat(StatsJson.scorersJson(tables, "PL").orElseThrow()).contains("\"updatedAt\":\"2026-11-30T09:12:00Z\"");
        assertThat(tables.scorersNeedReread("PL")).as("read with its update time kept: not again").isFalse();
    }

    @Test
    void aScorerTableSavedBeforeItsUpdateTimeWasKeptIsReadOnceMore() {
        store.markRefreshed("scorers/PL", Instant.parse("2026-11-30T17:34:15Z"));   // as an older version saved it
        assertThat(tables.scorersNeedReread("PL")).isTrue();
        assertThat(tables.scorersNeedReread("EL1")).as("never saved: read as usual, not 'again'").isFalse();
    }

    @Test
    void squadsNeedTheTeamsGoalApiId() {
        plTeams();
        api.answer("/teams/g3086/players", 200, "{\"data\":[{\"apiId\":\"3975994970\",\"name\":\"Mark Flekken\",\"type\":\"Goalkeepers\"},"
                + "{\"name\":\"no id\"}]}");
        assertThat(squad(3086)).isTrue();
        assertThat(StatsJson.squadJson(tables, 3086).orElseThrow()).contains("\"id\":" + new PlayerRepository(store).player(PlayerRepository.GOAL, "3975994970")
                .orElseThrow() + ",\"name\":\"Mark Flekken\",\"position\":\"Goalkeepers\"")
                .doesNotContain("no id");
        assertThat(squad(999)).isFalse();
        assertThat(api.count("/teams/g3086/players")).isEqualTo(1);
    }

    @Test
    void headToHeadKeepsFinishedMeetingsNewestFirst() {
        plTeams();
        api.answer(PL + "/fixtures", 200, "{\"data\":["
                + game(77, "2026/2027", "SCHEDULED", "Brentford", 3086, "Everton", 3073, "2026-11-29T15:00:00Z", null, null) + "]}");
        goal.saveFixtures("PL");
        api.answer("/h2h/g3086/g3073/direct", 200, "{\"data\":{\"matches\":["
                + "{\"match_date\":\"2025-09-20\",\"match_time\":\"15:00\",\"match_status\":\"Finished\",\"league_name\":\"Premier League\","
                + "\"match_hometeam_name\":\"Everton\",\"match_awayteam_name\":\"Brentford\",\"match_hometeam_score\":\"1\",\"match_awayteam_score\":\"1\"},"
                + "{\"match_date\":\"2026-04-18\",\"match_time\":\"13:30\",\"match_status\":\"Finished\",\"league_name\":\"Premier League\","
                + "\"match_hometeam_name\":\"Brentford\",\"match_awayteam_name\":\"Everton\",\"match_hometeam_score\":\"3\",\"match_awayteam_score\":\"0\"},"
                + "{\"match_date\":\"2026-11-29\",\"match_status\":\"\",\"match_hometeam_score\":\"\",\"match_awayteam_score\":\"\"}]}}");

        endpoints.read(GoalEndpoints::headToHead, gameId(77), () -> null);   // through Steward: fetched and saved
        String json = StatsJson.headToHeadJson(tables, gameId(77)).orElseThrow();
        assertThat(json).contains("\"numberOfMatches\":2").contains("\"totalGoals\":5");
        assertThat(json.indexOf("2026-04-18T13:30:00Z")).isLessThan(json.indexOf("2025-09-20T15:00:00Z"));
        endpoints.read(GoalEndpoints::headToHead, gameId(77), () -> null);   // saved this week: not asked again
        assertThat(goal.headToHeadPath(12345)).isEmpty();   // not a saved fixture: no call
        assertThat(api.count("/h2h/g3086/g3073/direct")).isEqualTo(1);
    }

    @Test
    void idsAndNamesComeFromTheBadgeWhenNeeded() {
        assertThat(GoalShapes.teamId(null, "https://media.goal-api.com/badges/3085_fulham.jpg")).isEqualTo(3085L);
        assertThat(GoalShapes.teamId("164", null)).isEqualTo(164L);
        assertThat(GoalShapes.teamId(null, "https://b/logo.png")).isNull();
        assertThat(GoalShapes.fullName("https://b/3099_sheffield-wednesday.jpg", "Sheffield Wed")).isEqualTo("Sheffield Wednesday");
        assertThat(GoalShapes.fullName("https://b/3099.jpg", "Sheffield Wed")).isEqualTo("Sheffield Wed");
        assertThat(JsonMaps.whole("4")).isEqualTo(4L);
        assertThat(JsonMaps.whole("")).isNull();
    }

    @Test
    void playerNamesMatchWithAnInitialOrWithoutAccents() {
        assertThat(GoalStats.sameName("z. tripic", "zan tripic")).isTrue();
        assertThat(GoalStats.sameName("zan tripic", "z tripic")).isTrue();
        assertThat(GoalStats.sameName("cole palmer", "cole palmer")).isTrue();
        assertThat(GoalStats.sameName("z. tripic", "a. tripic")).isFalse();
        assertThat(GoalStats.sameName("cole palmer", "colin palmer")).isFalse();
        assertThat(FootballRepository.plainName("Z. Tripić")).isEqualTo("z. tripic");
    }

    @Test
    void aMissingScorerKnownOnlyByHisInitialIsntTakenForSomeoneElseAtAnotherClub() {
        // the League One scorer table's "D. Ballard" of Leyton Orient (Dom Ballard, since moved on): the search finds
        // Daniel Ballard, filed under Northern Ireland: not him, so nobody (no defender, no Northern Ireland, no age)
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":34,\"name\":\"D. Ballard\"},\"team\":{\"id\":9},\"goals\":15},"
                + "{\"player\":{\"id\":35,\"name\":\"Morgan Rogers\"},\"team\":{\"id\":58},\"goals\":5}]}");
        api.answer("/players/search", 200, "{\"data\":[{\"apiId\":\"71915\",\"name\":\"Daniel Ballard\",\"type\":\"Defenders\","
                + "\"age\":\"27\",\"team\":{\"name\":\"Northern Ireland\"}}]}");
        assertThat(goal.findPlayer(9, "Leyton Orient", "D. Ballard")).isFalse();
        assertThat(Db.query(store, "SELECT COUNT(*) FROM team_players WHERE team_id = 9", rs -> rs.getInt(1))).containsExactly(0);
        assertThat(Db.query(store, "SELECT COUNT(*) FROM player_sources WHERE source = 'goal' AND source_id = '71915'", rs -> rs.getInt(1)))
                .containsExactly(0);

        // his whole name, filed under his country: him (who he is, not his country's numbers)
        api.answer("/players/search", 200, "{\"data\":[{\"apiId\":\"900\",\"name\":\"Morgan Rogers\",\"type\":\"Midfielders\","
                + "\"team\":{\"name\":\"England\"}}]}");
        assertThat(goal.findPlayer(58, "Aston Villa", "Morgan Rogers")).isTrue();
        // his initial, at his own club: him too
        api.answer("/players/search", 200, "{\"data\":[{\"apiId\":\"901\",\"name\":\"Daniel Ballard\",\"type\":\"Defenders\","
                + "\"team\":{\"name\":\"Leyton Orient\"}}]}");
        assertThat(goal.findPlayer(9, "Leyton Orient", "D. Ballard")).isTrue();
    }

    @Test
    void aMissingScorerIsLookedUpByHisGoalApiIdOnlyTheResultWithItIsHim() {
        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":34,\"name\":\"D. Ballard\"},\"team\":{\"id\":9},\"goals\":15}]}");
        tables.saveSquad(9, "{\"squad\":[]}");   // (his team's squad saved: him not in it)
        // the search finds two Ballards: Daniel (Northern Ireland) first, then Dominic (id 2966970302, now at Bristol City)
        api.answer("/players/search", 200, "{\"data\":[{\"apiId\":\"3073780095\",\"name\":\"Daniel Ballard\",\"type\":\"Defenders\","
                + "\"team\":{\"name\":\"Northern Ireland\"}},{\"apiId\":\"2966970302\",\"name\":\"Dominic Ballard\",\"type\":\"Forwards\","
                + "\"team\":{\"name\":\"Bristol City\"}}]}");
        assertThat(goal.findPlayer(9, "Leyton Orient", "D. Ballard", "2966970302")).isTrue();
        assertThat(StatsJson.squadJson(tables, 9).orElseThrow()).contains("\"position\":\"Forwards\"").contains("Bristol City")
                .doesNotContain("Defenders");
        // an id none of the results has: nobody
        api.answer("/players/search", 200, "{\"data\":[{\"apiId\":\"3073780095\",\"name\":\"Daniel Ballard\",\"team\":{\"name\":\"Leyton Orient\"}}]}");
        assertThat(goal.findPlayer(9, "Leyton Orient", "D. Ballard", "1")).isFalse();
    }

    // ---- History (spec 001): last season's results and any missing ones, read back page by page ----

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 3);   // last season began 1 Jul 2025

    /** A full page (100) of finished games, a day apart, the newest on newest. */
    private static String fullPage(int firstId, Instant newest) {
        StringBuilder page = new StringBuilder("{\"data\":[");
        for (int i = 0; i < GoalStats.PAGE; i++) {
            page.append(i > 0 ? "," : "").append(game(firstId + i, "2026/2027", "FINISHED", "Club 1", 1, "Club 2", 2,
                    newest.minusSeconds(86400L * i).toString(), "1-0", "0-0"));
        }
        return page.append("],\"pagination\":{\"hasMore\":true}}").toString();
    }

    private long savedGames() {
        return Db.first(store, "SELECT COUNT(*) FROM games WHERE competition = 'PL' AND status = 'FINISHED'", rs -> rs.getLong(1)).orElse(0L);
    }

    @Test
    void historyReadsBackToLastSeasonsStartSavesEveryFinishedGameAndIsMarkedComplete() {
        api.answer(PL + "/results", 200, fullPage(1000, Instant.parse("2026-11-30T15:00:00Z")));   // to 23 Aug 2026
        api.answer(PL + "/results", 200, "{\"data\":["
                + game(2001, "2025/2026", "FINISHED", "Club 3", 3, "Club 4", 4, "2026-05-24T15:00:00Z", "2-2", "1-1") + ","
                + game(2002, "2025/2026", "POSTPONED", "Club 3", 3, "Club 1", 1, "2026-03-01T15:00:00Z", null, null) + ","
                + game(2003, "2025/2026", "FINISHED", "Club 4", 4, "Club 2", 2, "2025-08-16T14:00:00Z", "0-1", "0-0") + ","
                + game(2004, "2024/2025", "FINISHED", "Club 2", 2, "Club 3", 3, "2025-05-25T15:00:00Z", "3-0", "1-0") + "],"
                + "\"pagination\":{\"hasMore\":true}}");
        assertThat(historyDue()).isTrue();
        assertThat(fetchHistory()).as("2 pages: the second reaches the season before last").isEqualTo(2);
        assertThat(api.last().query()).contains("offset=100");
        assertThat(savedGames()).as("100 this season + 2 finished last season; not the postponed one or 2024/25's").isEqualTo(102);
        assertThat(historyDue()).as("complete: not due until the next season").isFalse();
        assertThat(GoalStats.historyName("PL", TODAY)).isEqualTo("history/PL/2025-07-01");
    }

    @Test
    void historyCutShortKeepsWhatItSavedButIsntMarkedComplete() {
        api.answer(PL + "/results", 200, fullPage(1000, Instant.parse("2026-11-30T15:00:00Z")));
        api.answer(PL + "/results", 500, "{\"message\":\"down\"}");
        Assertions.assertThatThrownBy(this::fetchHistory).isInstanceOf(IllegalStateException.class);
        assertThat(savedGames()).as("the first page is kept").isEqualTo(100);
        assertThat(historyDue()).as("not logged, so it can be run again").isTrue();
    }

    @Test
    void historyStopsAtTheLastPage() {
        api.answer(PL + "/results", 200, "{\"data\":["
                + game(3001, "2025/2026", "FINISHED", "Club 1", 1, "Club 2", 2, "2025-09-13T14:00:00Z", "1-1", "0-0") + "],"
                + "\"pagination\":{\"hasMore\":false}}");
        assertThat(fetchHistory()).isEqualTo(1);
        assertThat(historyDue()).isFalse();
    }

    /** A league's history fetched as Refresh Matches does: through Steward, page by page, saved and logged. */
    private int fetchHistory() {
        endpoints.calls(GoalEndpoints::history).fetch(new Object[] {"PL", 1});
        return goal.historyPagesRead("PL");
    }

    private boolean historyDue() {
        return !endpoints.calls(GoalEndpoints::history).forEach("league", java.util.List.of("PL")).due().isEmpty();
    }
}
