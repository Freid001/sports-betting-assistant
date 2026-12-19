package io.github.freid001.sportsbettingassistant.service;

import static io.github.freid001.sportsbettingassistant.support.JsonOf.jsonMap;
import static io.github.freid001.sportsbettingassistant.support.Records.asMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.assertj.core.api.Assertions;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.model.actions.LiveRefresh;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiAllowance;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.TeamNames;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.support.GoalRefresh;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.MatchTimeline;
import io.github.freid001.sportsbettingassistant.support.Db;

/** Live Stats: xG estimate, stats layout, and when GOAL API calls are (and aren't) made. */
public class LiveServiceTest {

    static final String LEAGUE = "L1";

    @TempDir
    Path tmp;
    Store store;

    @BeforeEach
    void openStore() {
        store = TempStore.in(tmp);
        // the Premier League teams the tests use (GOAL API's names are the short names)
        Object[][] teams = {{1, "Tottenham Hotspur", "Tottenham"}, {2, "Ipswich Town", "Ipswich"}, {3, "Chelsea", "Chelsea"},
                {4, "Leeds United", "Leeds"}};
        for (Object[] t : teams) {
            Db.update(store, "INSERT INTO teams (id, name, short_name) VALUES (?, ?, ?)", t);
            Db.update(store, "INSERT INTO competition_teams (competition, team_id) VALUES ('PL', ?)", t[0]);
        }
    }

    /** A Premier League game in the saved odds (The Odds API's names), linked to its game as Refresh Odds does. */
    private void odds(String eventId, Instant kickoff, String home, String away) {
        Db.update(store, "INSERT INTO odds_events (id, sport, kickoff_at, home_team, away_team) VALUES (?, 'soccer_epl', ?, ?, ?)",
                eventId, kickoff.toString(), home, away);
        new GameRepository(store).linkOddsEvents();
    }

    /** The background refreshes the tests' services started: finished before the store closes (Windows can't delete an open file). */
    private final List<Thread> refreshes = new CopyOnWriteArrayList<>();

    @AfterEach
    void closeStore() throws InterruptedException {
        for (Thread t : refreshes) {
            t.join(5_000);
        }
        store.close();
    }

    /** Stands in for GOAL API: records every call and returns canned answers. */
    public static class FakeApi extends GoalApiClient {
        public final List<String> calls = new CopyOnWriteArrayList<>();
        public final Map<String, Map<String, Object>> answers = new ConcurrentHashMap<>();
        public final Set<String> failing = ConcurrentHashMap.newKeySet();
        public volatile long left = -1;   // calls left today, as Steward would say (-1: not known)
        public volatile Steward steward;  // counts each call, as the real client's guard does (null: none)

        public FakeApi() {
            super("test-key", "http://localhost");
        }

        @Override
        public long remaining() {
            return left;
        }

        @Override
        public Map<String, Object> usage() {
            return left < 0 ? Map.of() : Map.of("remaining", String.valueOf(left), "limit", "1000");
        }

        @Override
        public Map<String, Object> getJson(String path, Map<String, String> params) {
            calls.add(path);
            if (steward != null) {
                steward.hooks().spent(GoalApiAllowance.NAME, 1);
            }
            if (failing.contains(path)) {
                throw new IllegalStateException("GOAL API 500: down");
            }
            return answers.getOrDefault(path, Map.of("data", List.of()));
        }

        public long callsTo(String part) {
            return calls.stream().filter(c -> c.contains(part)).count();
        }
    }

    private LiveService service(FakeApi api, int maxGames) {
        return service(api, maxGames, Steward.forTests(new GoalApiAllowance()));
    }

    /** With the app's GoalEndpoints, run by this Steward (line-ups and highlights go through them). */
    private LiveService service(FakeApi api, int maxGames, Steward steward) {
        MockEnvironment env = new MockEnvironment().withProperty("goal-api.leagues.epl", LEAGUE);
        GoalRefresh.Live wiring = GoalRefresh.live(steward, api, store);
        LiveService live = new LiveService(api, wiring.goal(), wiring.endpoints(), env, store, 5, maxGames, 50);
        wiring.service().set(live);
        live.setTasks(r -> refreshes.add(Thread.startVirtualThread(r)));
        return live;
    }

    /** A fixture as GOAL API sends it (numbers and flags as text). */
    static Map<String, Object> fixture(String id, Instant kickoff, String status, boolean live) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", id);
        f.put("leagueId", LEAGUE);
        f.put("matchDate", LocalDate.ofInstant(kickoff, ZoneOffset.UTC).toString());
        f.put("kickoffUtc", kickoff.toString());
        f.put("homeTeamName", "Tottenham");
        f.put("awayTeamName", "Ipswich");
        f.put("homeTeamScore", live ? "1" : "null");
        f.put("awayTeamScore", live ? "0" : "null");
        f.put("matchStatus", status);
        f.put("matchLive", live ? "1" : "0");
        f.put("matchMinute", live ? "30" : "Not Started");
        f.put("matchElapsed", live ? "30" : "null");
        return f;
    }

    static Map<String, Object> data(Object... fixtures) {
        return Map.of("data", List.of(fixtures));
    }

    static Map<String, Object> statsBody() {
        List<Map<String, Object>> fullTime = List.of(
                row("Corners", "8", "1"),
                row("Shots Total", "14", "8"),
                row("Shots On Goal", "4", "2"),
                row("Shots Inside Box", "10", "6"),
                row("Shots Outside Box", "4", "2"),
                row("Dangerous Attacks", "82", "33"),
                row("Ball Possession", "56%", "44%"),
                row("Corners", "99", "99"));   // GOAL API repeats Corners; the first one counts
        List<Map<String, Object>> home = List.of(
                player("Son", "3", "1", "0"),
                player("Kane", "4", "3", "1"),
                player("Keeper", "0", "0", "0"));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("match", Map.of("fullTime", fullTime));
        d.put("players", Map.of("home", home, "away", List.of()));
        return Map.of("data", d);
    }

    private static Map<String, Object> row(String type, String home, String away) {
        return Map.of("type", type, "home", home, "away", away);
    }

    private static Map<String, Object> player(String name, String shots, String onTarget, String goals) {
        return Map.of("playerName", name, "shotsTotal", shots, "shotsOnGoal", onTarget, "goals", goals);
    }

    private static void waitFor(BooleanSupplier done) throws InterruptedException {
        long end = System.currentTimeMillis() + 3000;
        while (!done.getAsBoolean() && System.currentTimeMillis() < end) {
            Thread.sleep(20);
        }
    }

    // ---------------------------------------------------------------- xG estimate

    @Test
    void xgFromShotCounts() {
        // USA v Haiti: real xG was 1.47 v 0.87
        double[] xg = GoalData.xg(Map.of(
                "Shots Inside Box", new String[] {"11", "6"},
                "Shots Outside Box", new String[] {"3", "2"}));
        assertThat(xg[0]).isCloseTo(11 * 0.12 + 3 * 0.035, within(1e-9));
        assertThat(xg[1]).isCloseTo(6 * 0.12 + 2 * 0.035, within(1e-9));
    }

    @Test
    void penaltiesCountAtPenaltyValueNotAsInsideBoxShots() {
        double[] xg = GoalData.xg(Map.of(
                "Shots Inside Box", new String[] {"14", "10"},
                "Shots Outside Box", new String[] {"12", "2"},
                "Penalty", new String[] {"1", "1"}));
        assertThat(xg[0]).isCloseTo(13 * 0.12 + 12 * 0.035 + 0.76, within(1e-9));
        assertThat(xg[1]).isCloseTo(9 * 0.12 + 2 * 0.035 + 0.76, within(1e-9));
    }

    @Test
    void stoppageTimeIsCountedFromWhenAHalfFirstSatAt90() {
        Instant t = Instant.parse("2026-11-26T21:48:00Z");
        Map<String, Object> s = new HashMap<>(Map.of("id", "st1", "elapsed", "90", "period", "SECOND_HALF", "live", true));
        GoalData.stoppage(s, t);
        assertThat(s.get("extra")).isNull();                  // just got to 90
        s.remove("extra");
        GoalData.stoppage(s, t.plusSeconds(4 * 60 + 20));
        assertThat(s.get("extra")).isEqualTo("4");            // 90+4'
        Map<String, Object> sent = new HashMap<>(Map.of("id", "st1", "elapsed", "90", "period", "SECOND_HALF",
                "live", true, "extra", "6"));
        GoalData.stoppage(sent, t.plusSeconds(300));
        assertThat(sent.get("extra")).isEqualTo("6");         // GOAL API's own added minutes win
        Map<String, Object> first = new HashMap<>(Map.of("id", "st1", "elapsed", "44", "period", "FIRST_HALF", "live", true));
        GoalData.stoppage(first, t);
        assertThat(first.get("extra")).isNull();
    }

    private static Map<String, Object> game(String status, String period, String elapsed, String home, String away, boolean live) {
        Map<String, Object> f = new HashMap<>();
        f.put("status", status); f.put("period", period); f.put("elapsed", elapsed); f.put("minute", elapsed);
        f.put("homeScore", home); f.put("awayScore", away); f.put("live", live);
        return f;
    }

    private static Map<String, List<Map<String, Object>>> shooters(String side, Object... nameShotsOnTargetGoals) {
        List<Map<String, Object>> list = new ArrayList<>();
        for (int i = 0; i < nameShotsOnTargetGoals.length; i += 4) {
            list.add(Map.of("name", nameShotsOnTargetGoals[i], "shots", nameShotsOnTargetGoals[i + 1],
                    "onTarget", nameShotsOnTargetGoals[i + 2], "goals", nameShotsOnTargetGoals[i + 3]));
        }
        Map<String, List<Map<String, Object>>> m = new HashMap<>();
        m.put(side, list);
        m.put("home".equals(side) ? "away" : "home", List.of());
        return m;
    }

    private static Map<String, Object> cards(int homeYellow, int awayYellow, int homeRed, int awayRed) {
        return Map.of("rows", List.of(
                Map.of("label", "Yellow cards", "home", String.valueOf(homeYellow), "away", String.valueOf(awayYellow)),
                Map.of("label", "Red cards", "home", String.valueOf(homeRed), "away", String.valueOf(awayRed))));
    }

    @Test
    void theTimelineFindsKickOffGoalsWithScorersCardsShotsAndFullTime() {
        List<Map<String, Object>> sofar = new ArrayList<>();
        var ko = MatchTimeline.events(game("SCHEDULED", "NOT_STARTED", null, "0", "0", false),
                game("LIVE", "FIRST_HALF", "1", "0", "0", true), null, cards(0, 0, 0, 0), null, shooters("home"), sofar);
        assertThat(ko).extracting(e -> e.get("kind")).containsExactly("kickoff");

        var goal = MatchTimeline.events(game("LIVE", "FIRST_HALF", "22", "0", "0", true),
                game("LIVE", "FIRST_HALF", "23", "1", "0", true), cards(0, 0, 0, 0), cards(0, 1, 0, 0),
                shooters("home", "Kane", 2, 1, 0, "Son", 1, 0, 0), shooters("home", "Kane", 3, 2, 1, "Son", 2, 1, 0), sofar);
        assertThat(goal).extracting(e -> e.get("kind")).containsExactly("goal", "yellow", "shot");
        assertThat(goal.get(0)).containsEntry("player", "Kane").containsEntry("side", "home")
                .containsEntry("score", "1–0").containsEntry("minute", "23'");
        assertThat(goal.get(1)).containsEntry("side", "away");
        assertThat(goal.get(2)).containsEntry("player", "Son");   // Kane's shot on target was his goal: not twice

        sofar.addAll(goal);
        var noScorer = MatchTimeline.events(game("LIVE", "SECOND_HALF", "60", "1", "0", true),
                game("LIVE", "SECOND_HALF", "61", "2", "0", true), cards(0, 1, 0, 0), cards(0, 1, 0, 0),
                shooters("home", "Kane", 3, 2, 1), shooters("home", "Kane", 3, 2, 1), sofar);
        assertThat(noScorer.get(0)).containsEntry("kind", "goal").containsEntry("player", null);
        sofar.addAll(noScorer);
        var late = MatchTimeline.events(game("LIVE", "SECOND_HALF", "61", "2", "0", true),
                game("LIVE", "SECOND_HALF", "62", "2", "0", true), cards(0, 1, 0, 0), cards(0, 1, 0, 0),
                shooters("home", "Kane", 3, 2, 1), shooters("home", "Kane", 4, 3, 2), sofar);
        assertThat(late).isEmpty();   // the goal at 61' gets Kane filled in, not a new event
        assertThat(sofar.get(sofar.size() - 1)).containsEntry("player", "Kane");

        var ft = MatchTimeline.events(game("LIVE", "SECOND_HALF", "90", "2", "0", true),
                game("FINISHED", "FINISHED", null, "2", "0", true), cards(0, 1, 0, 0), cards(0, 1, 0, 0), null, null, sofar);
        assertThat(ft).extracting(e -> e.get("kind")).containsExactly("ft");
        assertThat(ft.get(0)).containsEntry("minute", "FT").containsEntry("score", "2–0");
    }

    @Test
    void substitutionsAndCommentaryMomentsWithAPlayerGoInTheTimeline() {
        var subs = MatchTimeline.officialSubs(JsonMaps.parse("{\"data\":[{\"time\":\"46\",\"substitution\":\"D. Welbeck | E. Emegha\","
                + "\"team\":\"away\"},{\"time\":\"72\",\"substitution\":\"Igor Jesus | D. Ndoye\",\"team\":\"home\"}]}"));
        assertThat(subs).extracting(e -> e.get("kind")).containsExactly("sub", "sub");
        assertThat(subs.get(0)).containsEntry("side", "away").containsEntry("player", "E. Emegha")
                .containsEntry("info", "for D. Welbeck").containsEntry("minute", "46'").containsEntry("half", 2);

        var said = MatchTimeline.commentary(JsonMaps.parse("{\"data\":["
                + "{\"time\":\"53:09\",\"text\":\"Nottingham shot on goal\",\"state\":\"J McAtee,\"},"
                + "{\"time\":\"12:40\",\"text\":\"Chelsea free kick\",\"state\":\"C Palmer\"},"
                + "{\"time\":\"05:22\",\"text\":\"Nottingham goal\",\"state\":\"\"},"
                + "{\"time\":\"20:01\",\"text\":\"Chelsea in possession\",\"state\":\"M Caicedo\"},"
                + "{\"time\":\"21:10\",\"text\":\"Chelsea attack\",\"state\":\"C Palmer\"},"
                + "{\"time\":\"22:30\",\"text\":\"Chelsea dangerous attack\",\"state\":\"C Palmer\"},"
                + "{\"time\":\"30:00\",\"text\":\"Chelsea shot on goal\",\"state\":\"\"}]}"), "Nottingham", "Chelsea");
        assertThat(said).extracting(e -> e.get("kind")).containsExactly("shot", "freekick", "attack", "danger");   // only with a player; not possession
        assertThat(said.get(0)).containsEntry("side", "home").containsEntry("player", "J McAtee")
                .containsEntry("minute", "54'").containsEntry("half", 2);
        assertThat(said.get(1)).containsEntry("side", "away").containsEntry("half", 1);
    }

    @Test
    void lineUpsAreRowsHomeFirstStartersThenSubsThenMissingAndNoneUntilAnnounced() {
        var rows = MatchTimeline.lineupsOf(JsonMaps.parse("{\"data\":{\"home\":{\"startingLineups\":["
                + "{\"lineupPlayer\":\"Matz Sels\",\"playerPosition\":\"Goalkeepers\",\"lineupNumber\":26}],"
                + "\"substitutes\":[{\"lineupPlayer\":\"Jair\",\"lineupPosition\":\"Defenders\",\"lineupNumber\":\"5\"}],"
                + "\"missingPlayers\":[{\"lineupPlayer\":\"Ola Aina\"}]},"
                + "\"away\":{\"startingLineups\":[{\"lineupPlayer\":\"R. Sanchez\",\"playerPosition\":\"Goalkeepers\"},{\"lineupPlayer\":\" \"}]}}}"));
        assertThat(rows).extracting(r -> r.get("side") + " " + r.get("role") + " " + r.get("name") + " " + r.get("number") + " " + r.get("position"))
                .containsExactly("home start Matz Sels 26 Goalkeepers", "home sub Jair 5 Defenders", "home missing Ola Aina null null",
                        "away start R. Sanchez null Goalkeepers");
        assertThat(MatchTimeline.lineupsOf(JsonMaps.parse("{\"data\":{\"home\":{\"startingLineups\":[],\"missingPlayers\":[{\"lineupPlayer\":\"X\"}]}}}")))
                .as("no starters yet: not announced").isEmpty();
        // the other usual shapes: startingXI / bench, a name under playerName or in a player object
        var other = MatchTimeline.lineupsOf(JsonMaps.parse("{\"data\":{\"home\":{\"startingXI\":[{\"playerName\":\"Matz Sels\"}],"
                + "\"bench\":[{\"player\":{\"name\":\"Jair\"}}]}}}"));
        assertThat(other).extracting(r -> r.get("role") + " " + r.get("name")).containsExactly("start Matz Sels", "sub Jair");
    }

    @Test
    void lineUpsAreOnlyFetchedWhenAskedNotBefore90MinutesThenSavedAndNeverAskedForAgain() {
        FakeApi api = new FakeApi();
        LiveService live = service(api, 5);
        var games = new GameRepository(store);
        String GOAL = GameRepository.GOAL;
        long early = games.link(GOAL, "fxEarly", "PL", Instant.now().plus(Duration.ofHours(3)).toString(), 1L, 2L).orElseThrow();
        long soon = games.link(GOAL, "fxSoon", "PL", Instant.now().plus(Duration.ofMinutes(30)).toString(), 3L, 4L).orElseThrow();

        assertThat(jsonMap(live.lineups(soon))).containsEntry("announced", false).containsEntry("calls", 1).containsKey("from");
        assertThat(api.calls).as("reading them: never a call").isEmpty();
        Assertions.assertThatThrownBy(() -> live.fetchLineups(early)).isInstanceOf(IllegalStateException.class);
        assertThat(api.calls).as("more than 90 minutes before kick-off: refused, no call").isEmpty();

        assertThat(jsonMap(live.fetchLineups(soon))).containsEntry("announced", false).containsKey("checkedAt");
        assertThat(api.callsTo("/fixtures/fxSoon/lineups")).as("not out yet: the one call asked for").isEqualTo(1);

        api.answers.put("/fixtures/fxSoon/lineups", JsonMaps.parse("{\"data\":{\"home\":{\"startingLineups\":[{\"lineupPlayer\":\"Matz Sels\"}]},"
                + "\"away\":{\"startingLineups\":[{\"lineupPlayer\":\"R. Sanchez\"}]}}}"));
        Map<String, Object> in = jsonMap(live.fetchLineups(soon));
        assertThat(in).containsEntry("announced", true);
        assertThat(JsonMaps.maps(in.get("players"))).extracting(p -> p.get("name")).containsExactly("Matz Sels", "R. Sanchez");
        assertThat(JsonMaps.maps(jsonMap(live.lineups(soon)).get("players"))).hasSize(2);
        jsonMap(live.fetchLineups(soon));
        assertThat(api.callsTo("/fixtures/fxSoon/lineups")).as("saved: never asked for again").isEqualTo(2);
    }

    @Test
    void followingAGameSavesItsLineUpsFromTheKeepersCallAtNoExtraCostAndSavedOnesNeedNoCall() {
        FakeApi api = new FakeApi();
        var games = new GameRepository(store);
        String GOAL = GameRepository.GOAL;
        long game = games.link(GOAL, "g1", "PL", Instant.now().minus(Duration.ofMinutes(10)).toString(), 1L, 2L).orElseThrow();
        api.answers.put("/fixtures/g1/lineups", JsonMaps.parse("{\"data\":{\"home\":{\"startingLineups\":["
                + "{\"lineupPlayer\":\"Matz Sels\",\"playerPosition\":\"Goalkeepers\"}]},"
                + "\"away\":{\"startingLineups\":[{\"lineupPlayer\":\"R. Sanchez\",\"playerPosition\":\"Goalkeepers\"}]}}}"));

        LiveService live = service(api, 20);
        live.timelinePart.keepLineups("g1", null);   // a followed game's first refresh: the keepers' call
        assertThat(api.callsTo("/lineups")).isEqualTo(1);
        assertThat(jsonMap(live.lineups(game))).as("the same call's line-ups, saved").containsEntry("announced", true);
        assertThat(api.callsTo("/lineups")).as("reading them: no call").isEqualTo(1);

        LiveService again = service(api, 20);          // (as after a restart: the keepers not known yet)
        again.timelinePart.keepLineups("g1", null);
        assertThat(api.callsTo("/lineups")).as("saved: the keepers come from them, no call").isEqualTo(1);
    }

    @Test
    void highlightsAreOnlyLookedForWhenAskedOneFoundIsKept() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        api.answers.put("/fixtures/date/" + LocalDate.ofInstant(ko, ZoneOffset.UTC), data(finishedSpurs("g1", ko)));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        LiveService live = service(api, 20);
        asMap(live.replay("e1", false, false));
        int before = api.calls.size();

        assertThat(jsonMap(live.highlights("g1", false))).doesNotContainKey("url");
        assertThat(api.calls).as("reading: no call").hasSize(before);

        api.answers.put("/videos/match/g1", JsonMaps.parse("{\"data\":[{\"url\":\"https://www.youtube.com/embed/abc\",\"title\":\"Highlights\"}]}"));
        assertThat(jsonMap(live.highlights("g1", true))).containsEntry("url", "https://www.youtube.com/embed/abc");
        assertThat(api.callsTo("/videos/match/g1")).as("asked: 1 call").isEqualTo(1);
        assertThat(jsonMap(live.highlights("g1", false))).as("kept").containsEntry("url", "https://www.youtube.com/embed/abc");
        assertThat(api.callsTo("/videos/match/g1")).isEqualTo(1);
    }

    @Test
    void theKeepersComeFromTheLineUps() {
        var gk = MatchTimeline.keepersOf(JsonMaps.parse("{\"data\":{\"home\":{\"startingLineups\":["
                + "{\"lineupPlayer\":\"Jair\",\"playerPosition\":\"Defenders\"},"
                + "{\"lineupPlayer\":\"Matz Sels\",\"playerPosition\":\"Goalkeepers\"}]},"
                + "\"away\":{\"startingLineups\":[{\"lineupPlayer\":\"R. Sanchez\",\"playerPosition\":\"Goalkeepers\"}]}}}"));
        assertThat(gk).containsExactly("Matz Sels", "R. Sanchez");
        assertThat(MatchTimeline.keepersOf(JsonMaps.parse("{\"data\":{}}"))).containsExactly(null, null);
    }

    @Test
    void goalApisOwnGoalsAndCardsGiveRealMinutesScorersAssistsAndPenalties() {
        Map<String, Object> goals = JsonMaps.parse("{\"data\":["
                + "{\"time\":\"5\",\"timeNum\":5,\"type\":\"GOAL\",\"homeScorer\":null,\"awayScorer\":\"C. Humphreys\","
                + "\"awayAssist\":\"A. Fletcher\",\"score\":\"0 - 1\",\"info\":null,\"scoreInfoTime\":\"1st Half\"},"
                + "{\"time\":\"34\",\"timeNum\":34,\"type\":\"GOAL\",\"homeScorer\":\"I. Hutchinson\",\"awayScorer\":null,"
                + "\"score\":\"1 - 2\",\"info\":\"Penalty\",\"scoreInfoTime\":\"1st Half\"},"
                + "{\"time\":\"90+3\",\"timeNum\":90,\"type\":\"GOAL\",\"homeScorer\":\"O. Bailey\",\"score\":\"2 - 3\","
                + "\"scoreInfoTime\":\"2nd Half\"}]}");
        var g = MatchTimeline.officialGoals(goals);
        assertThat(g).hasSize(3);
        assertThat(g.get(0)).containsEntry("side", "away").containsEntry("player", "C. Humphreys")
                .containsEntry("assist", "A. Fletcher").containsEntry("score", "0–1").containsEntry("minute", "5'")
                .containsEntry("half", 1).containsEntry("source", "api");
        assertThat(g.get(1)).containsEntry("side", "home").containsEntry("info", "Penalty");
        assertThat(g.get(2)).containsEntry("minute", "90+3'").containsEntry("half", 2);
        assertThat((int) g.get(2).get("order")).isGreaterThan((int) g.get(1).get("order"));

        Map<String, Object> cards = JsonMaps.parse("{\"data\":["
                + "{\"time\":\"11\",\"timeNum\":11,\"card\":\"yellow card\",\"homeFault\":null,\"awayFault\":\"B. Mumba\",\"scoreInfoTime\":\"1st Half\"},"
                + "{\"time\":\"33\",\"timeNum\":33,\"card\":\"red card\",\"homeFault\":null,\"awayFault\":\"B. Mumba\",\"scoreInfoTime\":\"1st Half\"}]}");
        var c = MatchTimeline.officialCards(cards);
        assertThat(c).extracting(e -> e.get("kind")).containsExactly("yellow", "red");
        assertThat(c.get(1)).containsEntry("player", "B. Mumba").containsEntry("side", "away").containsEntry("minute", "33'");
    }

    @Test
    void noXgWithoutShotSplit() {
        assertThat(GoalData.xg(Map.of("Shots Total", new String[] {"5", "3"}))).isNull();
    }

    // ---------------------------------------------------------------- stats layout

    @Test
    @SuppressWarnings("unchecked")
    void statsPutXgFirstAndKeepTheFirstCornersRow() {
        Map<String, Object> s = GoalData.computeStats(statsBody());
        List<Map<String, Object>> rows = (List<Map<String, Object>>) s.get("rows");
        assertThat(rows.get(0)).containsEntry("label", "xG (est.)").containsEntry("home", "1.34").containsEntry("away", "0.79");   // 10 x 0.12 + 4 x 0.035
        assertThat(rows).extracting(r -> r.get("label"))
                .containsSubsequence("Shots", "Shots on target", "Dangerous attacks", "Corners", "Possession");
        Map<String, Object> corners = rows.stream().filter(r -> r.get("label").equals("Corners")).findFirst().orElseThrow();
        assertThat(corners).containsEntry("home", "8");
    }

    @Test
    @SuppressWarnings("unchecked")
    void playersWithShotsOnlyMostOnTargetFirst() {
        List<Map<String, Object>> players = (List<Map<String, Object>>) GoalData.computeStats(statsBody()).get("homePlayers");
        assertThat(players).extracting(p -> p.get("name")).containsExactly("Kane", "Son");
        assertThat(players.get(0)).containsEntry("onTarget", 3).containsEntry("goals", 1);
    }

    @Test
    void summaryReadsLiveFlagAndTurnsNullTextIntoNull() {
        Map<String, Object> live = GoalData.summary(fixture("a", Instant.now(), "LIVE", true), "epl");
        assertThat(live).containsEntry("live", true).containsEntry("homeScore", "1").containsEntry("tournament", "epl");
        Map<String, Object> later = GoalData.summary(fixture("b", Instant.now(), "SCHEDULED", false), "epl");
        assertThat(later.get("homeScore")).isNull();
        assertThat(later.get("live")).isEqualTo(false);
    }

    // ---------------------------------------------------------------- when calls are made

    @Test
    void tickingA3pmGameAt7amMakesNoCallsUntilKickOff() {
        FakeApi api = new FakeApi();
        Instant kickoff = Instant.now().plus(Duration.ofHours(8));
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(fixture("g1", kickoff, "SCHEDULED", false)));
        LiveService live = service(api, 20);

        live.loadFixtures(true);
        assertThat(api.calls).containsExactly("/leagues/" + LEAGUE + "/fixtures");   // the pop-up's list: 1 call

        live.track(List.of("g1"));
        live.tick();
        live.tick();
        assertThat(api.calls).hasSize(1);                                             // nothing while waiting
        assertThat(asMap(live.state()).get("tracked")).isEqualTo(List.of("g1"));
    }

    @Test
    void atKickOffAGameStillSavedAsNotStartedIsRefreshedThenAtMostEachMinute() {
        FakeApi api = new FakeApi();
        LiveService live = service(api, 20);
        Instant ko = Instant.parse("2026-12-01T20:00:00Z");
        Map<String, Object> waiting = new LinkedHashMap<>(Map.of("id", "g1", "kickoff", ko.toString(), "live", false, "status", "SCHEDULED"));
        List<Map<String, Object>> on = List.of(waiting);

        live.lastRefresh = ko.minusSeconds(30);                                             // the last refresh: before kick-off
        assertThat(live.kickOffDue(on, ko.minusSeconds(10))).as("not kicked off yet").isFalse();
        assertThat(live.kickOffDue(on, ko.plusSeconds(5))).as("kick-off: at once, not at the next refresh").isTrue();
        live.lastRefresh = ko.plusSeconds(5);                                               // refreshed: GOAL API still says not started
        assertThat(live.kickOffDue(on, ko.plusSeconds(40))).as("not every tick").isFalse();
        assertThat(live.kickOffDue(on, ko.plusSeconds(66))).as("a minute later: again").isTrue();
        live.lastRefresh = ko.plus(Duration.ofMinutes(10)).minusSeconds(70);
        assertThat(live.kickOffDue(on, ko.plus(Duration.ofMinutes(11)))).as("kicking off late: after 10 minutes, back to the Data Refresh").isFalse();
        waiting.put("kickoff", ko.plus(Duration.ofMinutes(15)).toString());                // GOAL API's new kick-off time
        assertThat(live.kickOffDue(on, ko.plus(Duration.ofMinutes(15)).plusSeconds(5))).as("the new kick-off: checked at once").isTrue();
        waiting.put("live", true);
        assertThat(live.kickOffDue(on, ko.plus(Duration.ofMinutes(16)))).as("live: back to the Data Refresh").isFalse();
    }

    @Test
    void aGameAbandonedPartWayStopsItsCallsButASuspendedOneIsStillWatchedForTheRestart() throws InterruptedException {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofMinutes(60));
        Map<String, Object> f = fixture("g1", ko, "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        Map<String, Object> suspended = new LinkedHashMap<>(f);
        suspended.put("matchStatus", "SUSPENDED");
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(suspended));
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/fixtures/date/") == 1 && asMap(live.state()).get("lastRefresh") != null);
        assertThat(api.callsTo("/statistics")).as("suspended: no stats call").isZero();
        live.lastRefresh = Instant.now().minus(Duration.ofMinutes(30));                // the next Data Refresh
        live.tick();
        assertThat(api.callsTo("/fixtures/date/")).as("suspended: still watched, it may restart").isEqualTo(2);

        Map<String, Object> abandoned = new LinkedHashMap<>(f);
        abandoned.put("matchStatus", "ABANDONED");
        abandoned.put("matchLive", "0");
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(abandoned));
        live.lastRefresh = Instant.now().minus(Duration.ofMinutes(30));
        live.tick();                                                                   // reads it's abandoned
        int calls = api.calls.size();
        live.lastRefresh = Instant.now().minus(Duration.ofMinutes(30));
        live.tick();
        assertThat(api.calls).as("abandoned: no more calls").hasSize(calls);
    }

    @Test
    void aGameGoalApiNeverMarksFinishedIsNotRefreshedPast90AfterTwoAndAQuarterHours() {
        // Barnsley v Wycombe, 1 Dec: kick-off 19:45, GOAL API still "LIVE 90+" at 22:12
        Instant ko = Instant.parse("2026-12-01T19:45:00Z");
        Map<String, Object> f = new LinkedHashMap<>(Map.of("kickoff", ko.toString(), "live", true, "status", "LIVE",
                "period", "SECOND_HALF", "elapsed", "90"));
        assertThat(GoalData.isStuck(f, Instant.parse("2026-12-01T21:40:00Z"))).as("stoppage time, normal").isFalse();
        assertThat(GoalData.isStuck(f, Instant.parse("2026-12-01T22:12:00Z"))).isTrue();
        f.put("period", "EXTRA_TIME_SECOND_HALF");
        assertThat(GoalData.isStuck(f, Instant.parse("2026-12-01T22:12:00Z"))).as("extra time: still playing").isFalse();
        f.put("period", "SECOND_HALF");
        f.put("elapsed", "80");
        assertThat(GoalData.isStuck(f, Instant.parse("2026-12-01T22:12:00Z"))).as("a late kick-off at 80'").isFalse();
    }

    @Test
    void liveGameGetsScoresAndStatsThenWaitsForTheNextRefresh() throws InterruptedException {
        FakeApi api = new FakeApi();
        Instant kickoff = Instant.now().minus(Duration.ofMinutes(20));
        Map<String, Object> f = fixture("g1", kickoff, "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));                                  // refreshes straight away (in the background)
        waitFor(() -> api.callsTo("/statistics") == 1 && asMap(live.state()).get("lastRefresh") != null);
        assertThat(api.callsTo("/fixtures/date/")).isEqualTo(1);    // 1 scores call for the competition
        assertThat(api.callsTo("/statistics")).isEqualTo(1);        // 1 stats call for the game
        // the line-ups at the first refresh, though nothing happened (no goal, card or sub to read a feed for): ▶ gets them
        waitFor(() -> api.callsTo("/lineups") == 1);

        int before = api.calls.size();
        live.tick();                                                // within 5 minutes: no new calls
        assertThat(api.calls).hasSize(before);
        assertThat(asMap(live.match("g1")).get("stats")).isNotNull();
    }

    @Test
    void aStatsRefreshReadsTheCommentaryTooSoTheTimelineAndStatsAreFromTheSameMoment() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        api.answers.put("/fixtures/g1/commentary", JsonMaps.parse("{\"data\":[]}"));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/statistics") == 1 && api.callsTo("/commentary") == 1);
        assertThat(api.callsTo("/commentary")).as("the first refresh: both together").isEqualTo(1);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> on = (List<Map<String, Object>>) asMap(live.state()).get("fixtures");
        live.commentaryDue(on, Instant.now().plusSeconds(61));           // out of step: commentary read on its own
        live.lastRefresh = Instant.now().minus(Duration.ofMinutes(30));  // the stats are due
        live.tick();
        assertThat(api.callsTo("/statistics")).isEqualTo(2);
        assertThat(api.callsTo("/commentary")).as("read again with the stats: back in step").isEqualTo(3);
    }

    @Test
    void aLiveGamesCommentaryIsReadEveryMinuteForTheCommentaryCard() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        api.answers.put("/fixtures/g1/commentary", JsonMaps.parse("{\"data\":["
                + "{\"time\":\"01:34\",\"text\":\"Ipswich dangerous attack\",\"state\":\"N Jackson,\"},"
                + "{\"time\":\"00:40\",\"text\":\"Tottenham in possession\",\"state\":\"\"}]}"));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/commentary") == 1);

        live.tick();                                                     // within a minute: not again
        assertThat(api.callsTo("/commentary")).isEqualTo(1);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> on = (List<Map<String, Object>>) asMap(live.state()).get("fixtures");
        live.commentaryDue(on, Instant.now().plusSeconds(61));           // a minute on: read again
        assertThat(api.callsTo("/commentary")).isEqualTo(2);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> lines = (List<Map<String, Object>>) asMap(live.commentary("g1")).get("lines");
        assertThat(lines).extracting(l -> l.get("text")).containsExactly("in possession", "dangerous attack");
        assertThat(lines.get(1)).containsEntry("side", "away").containsEntry("player", "N Jackson")
                .containsEntry("kind", "danger").containsEntry("minute", "2'");
        assertThat(api.callsTo("/commentary")).isEqualTo(2);              // the card's read: no call
    }

    @Test
    void atHalfTimeTheStatsAndCommentaryAreReadOnceThenWaitForTheSecondHalf() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(50)), "HALF_TIME", true);
        f.put("matchMinute", "Half Time");
        f.put("matchPeriod", "HALF_TIME");
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/statistics") == 1 && api.callsTo("/commentary") == 1);

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> on = (List<Map<String, Object>>) asMap(live.state()).get("fixtures");
        live.commentaryDue(on, Instant.now().plusSeconds(60));            // half time: no more commentary
        assertThat(api.callsTo("/commentary")).isEqualTo(1);
        assertThat(live.quietHalfTime("g1", on.get(0), Instant.now(), Instant.now())).isTrue();

        Map<String, Object> second = new LinkedHashMap<>(on.get(0));      // the second half: read again
        second.put("status", "LIVE");
        second.put("period", "SECOND_HALF");
        second.put("minute", "46");
        assertThat(live.quietHalfTime("g1", second, Instant.now(), Instant.now())).isFalse();
    }

    @Test
    void stoppageTimeLinesSeenInTheFirstHalfOrAtHalfTimeAreTheFirstHalfsAndHalfTimeComesAfterThem() {
        var halves = new HashMap<String, Integer>();
        var atHalfTime = MatchTimeline.commentaryLines(JsonMaps.parse("{\"data\":["
                + "{\"time\":\"44:40\",\"text\":\"Aston Villa in possession\",\"state\":\"V Lindelof\"},"
                + "{\"time\":\"45:00\",\"text\":\"Half time\",\"state\":\"\"},"
                + "{\"time\":\"45:30\",\"text\":\"Ipswich in possession\",\"state\":\"\"}]}"), "Ipswich", "Aston Villa", 1, halves);
        assertThat(atHalfTime).extracting(l -> l.get("minute")).containsExactly("45'", "45+1'", "45+1'");   // Half time last, at 45+1'
        assertThat(atHalfTime.get(2)).containsEntry("text", "Half time");

        var secondHalf = MatchTimeline.commentaryLines(JsonMaps.parse("{\"data\":["
                + "{\"time\":\"45:30\",\"text\":\"Ipswich in possession\",\"state\":\"\"},"
                + "{\"time\":\"45:00\",\"text\":\"Half time\",\"state\":\"\"},"
                + "{\"time\":\"45:20\",\"text\":\"Aston Villa attack\",\"state\":\"J McGinn\"}]}"), "Ipswich", "Aston Villa", 2, halves);
        assertThat(secondHalf).extracting(l -> l.get("text")).containsExactly("in possession", "Half time", "attack");
        assertThat(secondHalf.get(0)).containsEntry("half", 1).containsEntry("minute", "45+1'");   // seen at half time
        assertThat(secondHalf.get(2)).containsEntry("half", 2).containsEntry("minute", "46'");     // new in the second half
    }

    @Test
    void fullTimeComesLastEvenWhenGoalApiStampsItBeforeTheStoppageTimeLines() {
        var lines = MatchTimeline.commentaryLines(JsonMaps.parse("{\"data\":["
                + "{\"time\":\"90:30\",\"text\":\"Full time\",\"state\":\"\"},"
                + "{\"time\":\"93:10\",\"text\":\"AFC Wimbledon yellow card\",\"state\":\"S. Seddon\"},"
                + "{\"time\":\"92:40\",\"text\":\"Barnsley in possession\",\"state\":\"J Shepherd\"}]}"),
                "AFC Wimbledon", "Barnsley", 2, new HashMap<>());
        assertThat(lines).extracting(l -> l.get("text")).containsExactly("in possession", "yellow card", "Full time");
        assertThat(lines.get(2)).as("at the stoppage time played").containsEntry("minute", "90+4'").containsEntry("half", 2)
                .containsEntry("sec", 299_999);
        assertThat(lines.get(1)).containsEntry("minute", "90+4'");
    }

    @Test
    void onlyTheFeedBehindTheScoreOrStatsIsReadAndAMissingNameIsTriedTwiceMore() {
        FakeApi api = new FakeApi();
        LiveService live = service(api, 20);
        Instant[] now = {Instant.parse("2026-11-29T15:30:00Z")};
        live.clock = () -> now[0];
        Map<String, Object> f = new LinkedHashMap<>(Map.of("homeScore", "1", "awayScore", "0"));
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("rows", List.of(Map.of("label", "Yellow cards", "home", "0", "away", "0")));

        Set<String> first = live.behind("g1", f, s);
        assertThat(first).containsExactly("goals");                               // a goal: only /events
        live.refreshOfficial("g1", first, false);                                 // GOAL API has no scorer yet
        // a refresh every minute for 20 minutes: retried at the next refresh (1'), then a last time 5 minutes later (6')
        List<Integer> readAt = new ArrayList<>();
        for (int minute = 1; minute <= 20; minute++) {
            now[0] = now[0].plusSeconds(60);
            Set<String> parts = live.behind("g1", f, s);
            if (!parts.isEmpty()) {
                live.refreshOfficial("g1", parts, false);
                readAt.add(minute);
            }
        }
        assertThat(readAt).containsExactly(1, 6);
        assertThat(api.callsTo("/events")).isEqualTo(3);                          // the first read and 2 more, then it waits
        assertThat(api.callsTo("/cards")).isZero();
        assertThat(api.callsTo("/substitutions")).isZero();

        f.put("homeScore", "2");                                                  // another goal: read again, and named
        api.answers.put("/fixtures/g1/events", JsonMaps.parse("{\"data\":["
                + "{\"time\":\"5\",\"type\":\"GOAL\",\"homeScorer\":\"H. Kane\",\"score\":\"1 - 0\",\"scoreInfoTime\":\"1st Half\"},"
                + "{\"time\":\"50\",\"type\":\"GOAL\",\"homeScorer\":\"Son\",\"score\":\"2 - 0\",\"scoreInfoTime\":\"2nd Half\"}]}"));
        live.refreshOfficial("g1", live.behind("g1", f, s), false);
        assertThat(live.behind("g1", f, s)).isEmpty();                            // both named: nothing more to read
        assertThat(api.callsTo("/events")).isEqualTo(4);
    }

    @Test
    void aCardInTheCommentaryNoNamedCardMatchesIsReadForEvenWhenTheStatsLookUpToDate() {
        // GOAL API's cards feed named a manager's card the stats don't count: 2 named, the stats say 1; a new card
        // in the commentary at 90+1' must still be asked for
        FakeApi api = new FakeApi();
        LiveService live = service(api, 20);
        api.answers.put("/fixtures/g1/cards", JsonMaps.parse("{\"data\":["
                + "{\"time\":\"12\",\"card\":\"yellow card\",\"homeFault\":\"R. Calafiori\",\"scoreInfoTime\":\"1st Half\"},"
                + "{\"time\":\"14\",\"card\":\"yellow card\",\"homeFault\":\"M. Arteta\",\"scoreInfoTime\":\"1st Half\"}]}"));
        live.refreshOfficial("g1", Set.of("cards"), false);
        Map<String, Object> f = Map.of("homeScore", "0", "awayScore", "0");
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("rows", List.of(Map.of("label", "Yellow cards", "home", "2", "away", "0")));
        assertThat(live.behind("g1", f, s)).as("2 named, 2 in the stats: up to date").isEmpty();
        // the commentary: the 12' card (named) and a new one at 90+1' (91st minute: 90:30 on the clock)
        live.useCommentary("g1", List.of(
                new LinkedHashMap<>(Map.of("kind", "yellow", "side", "home", "sec", 100_000 + 11 * 60 + 30, "minute", "12'")),
                new LinkedHashMap<>(Map.of("kind", "yellow", "side", "home", "sec", 200_000 + 90 * 60 + 30, "minute", "90+1'"))));
        assertThat(live.behind("g1", f, s)).as("the 90+1' card matches nothing named: read the cards feed").containsExactly("cards");
    }

    @Test
    void aCardOrASubstitutionInTheStatsReadsJustThatFeed() {
        LiveService live = service(new FakeApi(), 20);
        Map<String, Object> f = Map.of("homeScore", "0", "awayScore", "0");
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("rows", List.of(Map.of("label", "Yellow cards", "home", "0", "away", "1")));
        assertThat(live.behind("g1", f, s)).containsExactly("cards");
        s.put("subs", List.of(1, 0));
        assertThat(live.behind("g2", f, s)).containsExactly("cards", "subs");
        assertThat(live.behind("g3", f, Map.of("rows", List.of()))).isEmpty();     // nothing happened: no calls
        assertThat(GoalData.statsFromRows(List.of(row("Substitution", "2", "1"))).get("subs")).isEqualTo(List.of(2, 1));
    }

    @Test
    void statsGoalApiListsWithNoNumbersAreLeftOutAndGiveNoXg() {
        // Mansfield v Stockport, 22': GOAL API sent the shot rows with empty values; the card showed blank rows and xG 0.00
        Map<String, Object> s = GoalData.statsFromRows(List.of(
                row("Shots Total", "", ""), row("Shots Inside Box", "", ""), row("Shots Outside Box", " ", ""),
                row("Corners", "2", "0"), row("Fouls", "1", "")));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> rows = (List<Map<String, Object>>) s.get("rows");
        assertThat(rows).extracting(r -> r.get("label")).containsExactly("Corners", "Fouls");
        assertThat(s).doesNotContainKey("xg");
    }

    @Test
    void liveCommentaryOffMakesNoCommentaryCallsAndOnItFollowsRefreshDataLive() {
        FakeApi api = new FakeApi();
        LiveService live = service(api, 20);
        var settings = SettingsService.on(store);
        live.setSettings(settings);
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        live.loadFixtures(true);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> on = (List<Map<String, Object>>) asMap(live.state()).get("fixtures");

        settings.setLiveCommentary(false);
        live.commentaryDue(on, Instant.now());
        assertThat(api.callsTo("/commentary")).isZero();
        assertThat(asMap(live.commentary("g1"))).containsEntry("off", true).containsEntry("everySeconds", 0L);

        settings.setLiveCommentary(true);
        settings.setLiveRefreshMinutes(5);                                 // Data Refresh every 5 minutes
        live.commentaryDue(on, Instant.now());
        live.commentaryDue(on, Instant.now().plusSeconds(120));
        assertThat(api.callsTo("/commentary")).isEqualTo(1);
        live.commentaryDue(on, Instant.now().plusSeconds(301));
        assertThat(api.callsTo("/commentary")).isEqualTo(2);
        assertThat(asMap(live.commentary("g1"))).containsEntry("everySeconds", 300L);
    }

    @Test
    void commentaryLinesSayWhatHappenedWithoutTheTeamsName() {
        var lines = MatchTimeline.commentaryLines(JsonMaps.parse("{\"data\":["
                + "{\"time\":\"16:05\",\"text\":\"Aston Villa goal\",\"state\":\"\"},"
                + "{\"time\":\"17:20\",\"text\":\"Ipswich shot off goal\",\"state\":\"\"},"
                + "{\"time\":\"11:00\",\"text\":\"Ipswich goal kick\",\"state\":\"C Walton\"},"
                + "{\"time\":\"92:10\",\"text\":\"Aston Villa attack\",\"state\":\"J McGinn,\"},"
                + "{\"time\":\"45:00\",\"text\":\"Half time\",\"state\":\"\"}]}"), "Ipswich", "Aston Villa");
        assertThat(lines).extracting(l -> l.get("kind")).containsExactly("goalkick", "goal", "miss", "other", "attack");
        assertThat(lines.get(1)).containsEntry("side", "away").containsEntry("player", null).containsEntry("minute", "17'");
        assertThat(lines.get(3)).containsEntry("side", null).containsEntry("text", "Half time");
        assertThat(lines.get(4)).containsEntry("minute", "90+3'").containsEntry("player", "J McGinn");
    }

    @Test
    @SuppressWarnings("unchecked")
    void clearDataMakesItForgetTheGamesItHeld() {
        FakeApi api = new FakeApi();
        api.answers.put("/leagues/" + LEAGUE + "/fixtures",
                data(fixture("g1", Instant.now().plus(Duration.ofHours(5)), "SCHEDULED", false)));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        assertThat((List<Object>) asMap(live.state()).get("fixtures")).isNotEmpty();

        live.onCleared(new Store.DataCleared(null));

        assertThat((List<Object>) asMap(live.state()).get("fixtures")).isEmpty();
        assertThat((List<Object>) asMap(live.state()).get("tracked")).isEmpty();
        assertThat(asMap(live.state()).get("lastRefresh")).isNull();
    }

    @Test
    void pausesWhenFewCallsAreLeft() throws InterruptedException {
        FakeApi api = new FakeApi();
        api.left = 10;
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));
        waitFor(() -> asMap(live.state()).get("warning") != null);
        assertThat(String.valueOf(asMap(live.state()).get("warning"))).startsWith("Paused");
        assertThat(api.callsTo("/statistics")).isZero();
    }

    @Test
    void trackIgnoresUnknownGamesAndStopsAtTheLimit() {
        FakeApi api = new FakeApi();
        Instant later = Instant.now().plus(Duration.ofHours(5));
        api.answers.put("/leagues/" + LEAGUE + "/fixtures",
                data(fixture("a", later, "SCHEDULED", false), fixture("b", later, "SCHEDULED", false),
                     fixture("c", later, "SCHEDULED", false)));
        LiveService live = service(api, 2);
        live.loadFixtures(true);

        live.track(new ArrayList<>(List.of("nope", "a", "b", "c")));
        assertThat(asMap(live.state()).get("tracked")).isEqualTo(List.of("a", "b"));
    }

    @Test
    void ticksAreKeptAfterARestart() {
        FakeApi api = new FakeApi();
        api.answers.put("/leagues/" + LEAGUE + "/fixtures",
                data(fixture("g1", Instant.now().plus(Duration.ofHours(5)), "SCHEDULED", false)));
        service(api, 20).loadFixtures(true);
        service(api, 20).track(List.of("g1"));

        LiveService restarted = service(new FakeApi(), 20);
        assertThat(asMap(restarted.state()).get("tracked")).isEqualTo(List.of("g1"));
    }

    // ---------------------------------------------------------------- more cases

    @Test
    void theGamesListIsReusedForThreeHours() {
        FakeApi api = new FakeApi();
        LiveService live = service(api, 20);
        live.loadFixtures(false);
        live.loadFixtures(false);
        assertThat(api.callsTo("/fixtures")).isEqualTo(1);
        live.loadFixtures(true);                                   // forced: fetched again
        assertThat(api.callsTo("/fixtures")).isEqualTo(2);
    }

    @Test
    void aCompetitionThatFailsToLoadIsNamedInTheWarning() {
        FakeApi api = new FakeApi();
        api.failing.add("/leagues/" + LEAGUE + "/fixtures");
        Map<String, Object> state = asMap(service(api, 20).loadFixtures(true));
        assertThat(String.valueOf(state.get("warning"))).isEqualTo("Couldn't load games for: epl");
    }

    @Test
    void aFinishedGameGetsItsFinalStatsOnceThenStops() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(110)), "FINISHED", false);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/statistics") == 1);
        assertThat(api.callsTo("/statistics")).isEqualTo(1);
        assertThat(String.valueOf(((Map<?, ?>) asMap(live.match("g1")).get("stats")).get("final"))).isEqualTo("true");
        assertThat(asMap(live.state()).get("watching")).isEqualTo(false);   // nothing left to refresh
    }

    @Test
    void postponedGamesAreNotRefreshed() {
        FakeApi api = new FakeApi();
        api.answers.put("/leagues/" + LEAGUE + "/fixtures",
                data(fixture("g1", Instant.now().minus(Duration.ofMinutes(10)), "POSTPONED", false)));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        live.tick();
        assertThat(api.calls).hasSize(1);
    }

    @Test
    void aStatsErrorIsShownAsAWarningAndTheRestCarriesOn() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.failing.add("/fixtures/g1/statistics");
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));
        waitFor(() -> asMap(live.state()).get("lastRefresh") != null);
        assertThat(String.valueOf(asMap(live.state()).get("warning"))).startsWith("Last refresh had errors");
        assertThat(asMap(live.match("g1")).get("stats")).isNull();
    }

    @Test
    void gamesFromBeforeYesterdayAreForgotten() {
        FakeApi api = new FakeApi();
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(
                fixture("old", Instant.now().minus(Duration.ofDays(2)), "FINISHED", false),
                fixture("new", Instant.now().plus(Duration.ofHours(2)), "SCHEDULED", false)));
        LiveService live = service(api, 20);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fixtures = (List<Map<String, Object>>) asMap(live.loadFixtures(true)).get("fixtures");
        assertThat(fixtures).extracting(x -> x.get("id")).containsExactly("new");
    }

    @Test
    void unknownGameHasNoData() {
        Map<String, Object> m = asMap(service(new FakeApi(), 20).match("nope"));
        assertThat(m.get("fixture")).isNull();
        assertThat(m.get("tracked")).isEqualTo(false);
        assertThat(m.get("stats")).isNull();
    }

    @Test
    void twoTickedGamesInOneCompetitionShareOneScoresCall() throws InterruptedException {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofMinutes(30));
        Map<String, Object> a = fixture("a", ko, "LIVE", true), b = fixture("b", ko, "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(a, b));
        api.answers.put("/fixtures/date/" + a.get("matchDate"), data(a, b));
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("a", "b"));
        waitFor(() -> api.callsTo("/statistics") == 2);
        assertThat(api.callsTo("/fixtures/date/")).isEqualTo(1);
        assertThat(api.callsTo("/statistics")).isEqualTo(2);
    }

    @Test
    void aFailingScoresCallIsAWarningAndStatsAreStillFetched() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.failing.add("/fixtures/date/" + f.get("matchDate"));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);

        live.track(List.of("g1"));
        waitFor(() -> asMap(live.state()).get("lastRefresh") != null);
        assertThat(String.valueOf(asMap(live.state()).get("warning"))).contains("Last refresh had errors");
        assertThat(asMap(live.match("g1")).get("stats")).isNotNull();
    }

    @Test
    void gamesThatEndedHoursAgoAreNotRefreshed() {
        FakeApi api = new FakeApi();
        api.answers.put("/leagues/" + LEAGUE + "/fixtures",
                data(fixture("g1", Instant.now().minus(Duration.ofHours(4)), "LIVE", true)));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        live.tick();
        assertThat(api.calls).hasSize(1);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theCommentarySurvivesARestart() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        api.answers.put("/fixtures/g1/commentary", JsonMaps.parse("{\"data\":["
                + "{\"time\":\"01:34\",\"text\":\"Ipswich dangerous attack\",\"state\":\"N Jackson,\"},"
                + "{\"time\":\"00:40\",\"text\":\"Tottenham in possession\",\"state\":\"\"}]}"));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/commentary") == 1 && api.callsTo("/statistics") == 1);
        waitFor(() -> asMap(live.state()).get("lastRefresh") != null);
        Object readAt = asMap(live.commentary("g1")).get("updatedAt");
        // a Full time line saved by an earlier version, as "FT": mended to the stoppage time played when loaded
        Db.update(store, "INSERT INTO live_commentary (game_id, seq, clock, half, minute, sort_order, side, player, kind, text) "
                + "SELECT game_id, 99, '90:30', 2, 'FT', 299999, NULL, NULL, 'other', 'Full time' FROM live_commentary LIMIT 1");

        LiveService restarted = service(new FakeApi(), 20);   // (it used to be in memory only: a restart lost it)
        List<Map<String, Object>> lines = (List<Map<String, Object>>) asMap(restarted.commentary("g1")).get("lines");
        assertThat(lines).extracting(l -> l.get("text")).containsExactly("in possession", "dangerous attack", "Full time");
        assertThat(lines.get(2)).containsEntry("minute", "90'");   // (no second-half stoppage lines here)
        lines = lines.subList(0, 2);
        assertThat(lines.get(1)).containsEntry("side", "away").containsEntry("player", "N Jackson")
                .containsEntry("kind", "danger").containsEntry("minute", "2'").containsEntry("half", 1);
        assertThat(lines.get(0).get("sec")).isEqualTo(100_040);
        assertThat(asMap(restarted.commentary("g1")).get("updatedAt")).isEqualTo(readAt);

        restarted.onCleared(new Store.DataCleared(null));   // Clear Data: gone too
        assertThat((List<Object>) asMap(restarted.commentary("g1")).get("lines")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void statsSurviveARestart() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/statistics") == 1);
        waitFor(() -> asMap(live.state()).get("lastRefresh") != null);

        FakeApi fresh = new FakeApi();
        LiveService restarted = service(fresh, 20);
        @SuppressWarnings("unchecked")
        Map<String, Object> stats = (Map<String, Object>) asMap(restarted.match("g1")).get("stats");
        assertThat(stats.get("xg")).isEqualTo(List.of(1.34, 0.79));
        assertThat((List<Map<String, Object>>) stats.get("rows")).extracting(r -> r.get("label"))
                .startsWith("xG (est.)", "Shots", "Shots on target");
        assertThat((List<Map<String, Object>>) stats.get("homePlayers")).extracting(p -> p.get("name")).containsExactly("Kane", "Son");
        assertThat(asMap(restarted.state()).get("tracked")).isEqualTo(List.of("g1"));
        assertThat(asMap(restarted.state()).get("lastRefresh")).isNotNull();
        restarted.tick();                                  // refreshed less than 5 minutes ago: the stats wait
        assertThat(fresh.calls).containsExactly("/fixtures/g1/commentary");   // (the commentary: every minute)
    }

    @Test
    @SuppressWarnings("unchecked")
    void everyShooterIsKeptMostOnTargetFirstAndOddValuesCountAsZero() {
        List<Map<String, Object>> players = new ArrayList<>();
        for (int i = 1; i <= 7; i++) {
            players.add(player("P" + i, String.valueOf(i), String.valueOf(i % 3), "0"));
        }
        players.add(player("Odd", "two", "x", "0"));
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("match", Map.of("fullTime", List.of(row("Shots Outside Box", "4", "x"))));
        d.put("players", Map.of("home", players, "away", "not a list"));
        Map<String, Object> s = GoalData.computeStats(Map.of("data", d));

        List<Map<String, Object>> home = (List<Map<String, Object>>) s.get("homePlayers");
        assertThat(home).hasSize(7);   // P1-P7 all had a shot; Odd (no number) has none
        assertThat(home.get(0).get("onTarget")).isEqualTo(2);
        assertThat((List<Object>) s.get("awayPlayers")).isEmpty();
        assertThat((List<Double>) s.get("xg")).containsExactly(0.14, 0.0);   // no inside-box count: outside only
    }

    @Test
    void statsWithNothingInThemGiveAnEmptyTable() {
        Map<String, Object> s = GoalData.computeStats(Map.of("data", "nothing"));
        assertThat((List<?>) s.get("rows")).isEmpty();
        assertThat(s.get("xg")).isNull();
    }

    @Test
    void statusWordsForFinishedAndCalledOff() {
        LiveService live = service(new FakeApi(), 20);
        for (String st : new String[] {"FT", "AET", "AFTER_PENALTIES", "FINISHED"}) {
            Map<String, Object> f = GoalData.summary(fixture("x", Instant.now(), st, false), "epl");
            assertThat(f.get("status")).isEqualTo(st);
        }
        assertThat(asMap(live.state()).get("watching")).isEqualTo(false);
    }


    // ---------------------------------------------------------------- replay a game once (snapshots)

    /** Spurs v Ipswich as GOAL API sent it after full time: 1-0 at half time, 2-0 at the end. */
    private static Map<String, Object> finishedSpurs(String id, Instant kickoff) {
        Map<String, Object> f = new LinkedHashMap<>(fixture(id, kickoff, "FINISHED", false));
        f.put("homeTeamScore", "2");
        f.put("awayTeamScore", "0");
        f.put("homeTeamHalftimeScore", "1");
        f.put("awayTeamHalftimeScore", "0");
        f.put("matchMinute", "Finished");
        f.put("matchPeriod", "FINISHED");
        return f;
    }

    private static Map<String, Object> statsWithHalves() {
        Map<String, Object> d = new LinkedHashMap<>();
        d.put("match", Map.of(
                "fullTime", List.of(row("Shots On Goal", "9", "3"), row("Shots Inside Box", "16", "5"),
                        row("Shots Outside Box", "2", "6"), row("Dangerous Attacks", "59", "41"), row("Corners", "8", "6")),
                "firstHalf", List.of(row("Shots On Goal", "7", "2"), row("Shots Inside Box", "11", "2"),
                        row("Shots Outside Box", "2", "2"), row("Dangerous Attacks", "41", "16"), row("Corners", "5", "2")),
                "secondHalf", List.of()));
        d.put("players", Map.of("home", List.of(player("Solanke", "4", "2", "1")), "away", List.of()));
        return Map.of("data", d);
    }

    @Test
    @SuppressWarnings("unchecked")
    void replayFindsAPastGameThroughItsGameAndSavesHalfTimeAndFullTimeSnapshots() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(4));
        String date = LocalDate.ofInstant(ko, ZoneOffset.UTC).toString();
        Map<String, Object> other = new LinkedHashMap<>(finishedSpurs("other", ko));
        other.put("homeTeamName", "Chelsea");
        other.put("awayTeamName", "Leeds");
        api.answers.put("/fixtures/date/" + date, data(other, finishedSpurs("g1", ko)));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        LiveService live = service(api, 20);

        Map<String, Object> m = asMap(live.replay("e1"));

        // not saved as finished yet: the day's games to find it, the stats, then goals, cards, subs and the commentary
        // (no line-ups: they only name the keeper on saves spotted while it's played)
        assertThat(api.calls).containsExactly("/fixtures/date/" + date, "/fixtures/g1/statistics", "/fixtures/g1/events",
                "/fixtures/g1/cards", "/fixtures/g1/substitutions", "/fixtures/g1/commentary");
        assertThat(((Map<String, Object>) m.get("fixture")).get("id")).isEqualTo("g1");
        assertThat(m.get("tracked")).isEqualTo(true);
        List<Map<String, Object>> snaps = (List<Map<String, Object>>) m.get("snapshots");
        assertThat(snaps).extracting(x -> x.get("period")).containsExactly("HT", "FT");
        assertThat(snaps.get(0).get("homeScore")).isEqualTo("1");
        assertThat(snaps.get(1).get("homeScore")).isEqualTo("2");
        List<Double> htXg = (List<Double>) snaps.get(0).get("xg");
        assertThat(htXg.get(0)).isCloseTo(11 * 0.12 + 2 * 0.035, within(0.01));
        assertThat(((Map<String, Object>) m.get("stats")).get("final")).isEqualTo(true);
    }

    @Test
    @SuppressWarnings("unchecked")
    void postMatchOfAGameRefreshMatchesSavedIsOneCallForItsStats() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        long game = Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'odds'", rs -> rs.getLong(1)).orElseThrow();
        // Refresh Matches saved it finished, with GOAL API's id and the scores
        Db.update(store, "UPDATE games SET status = 'FINISHED', home_goals = 2, away_goals = 0, ht_home = 1, ht_away = 0 WHERE id = ?", game);
        new GameRepository(store).alsoKnownAs(game, GameRepository.GOAL, "g1");
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        LiveService live = service(api, 20);

        Map<String, Object> m = asMap(live.replay("e1", false, false));

        assertThat(api.calls).as("no day look-up, no feeds").containsExactly("/fixtures/g1/statistics");
        Map<String, Object> f = (Map<String, Object>) m.get("fixture");
        assertThat(f).containsEntry("id", "g1").containsEntry("homeScore", "2").containsEntry("awayScore", "0")
                .containsEntry("status", "FINISHED");
        List<Map<String, Object>> snaps = (List<Map<String, Object>>) m.get("snapshots");
        assertThat(snaps).extracting(x -> x.get("period")).containsExactly("HT", "FT");   // both halves, one call
        assertThat(snaps.get(0).get("homeScore")).isEqualTo("1");
        assertThat(asMap(live.match("g1"))).isNotNull();
        assertThat(api.calls).as("opening its page again: no hidden calls").hasSize(1);
    }

    @Test
    void postMatchFollowsLiveCommentaryInSettings() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        long game = Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'odds'", rs -> rs.getLong(1)).orElseThrow();
        Db.update(store, "UPDATE games SET status = 'FINISHED', home_goals = 2, away_goals = 0 WHERE id = ?", game);
        new GameRepository(store).alsoKnownAs(game, GameRepository.GOAL, "g1");
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        LiveService live = service(api, 20);
        var settings = SettingsService.on(store);
        live.setSettings(settings);
        settings.setLiveCommentary(false);
        settings.setLiveRefreshMinutes(0);   // (Data Refresh off doesn't matter here: Post-Match is by hand)
        asMap(live.replay("e1", false, true));
        assertThat(api.calls).as("Live Commentary off: no commentary call").containsExactly("/fixtures/g1/statistics");
    }

    @Test
    void postMatchWithCommentaryOnlyIsTwoCalls() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        long game = Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'odds'", rs -> rs.getLong(1)).orElseThrow();
        Db.update(store, "UPDATE games SET status = 'FINISHED', home_goals = 2, away_goals = 0 WHERE id = ?", game);
        new GameRepository(store).alsoKnownAs(game, GameRepository.GOAL, "g1");
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        service(api, 20).replay("e1", false, true);
        assertThat(api.calls).containsExactly("/fixtures/g1/statistics", "/fixtures/g1/commentary");
    }

    @Test
    @SuppressWarnings("unchecked")
    void replayedGamesAreKeptAfterARestartAndNotForgottenAfterADay() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(4));
        String date = LocalDate.ofInstant(ko, ZoneOffset.UTC).toString();
        api.answers.put("/fixtures/date/" + date, data(finishedSpurs("g1", ko)));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        service(api, 20).replay("e1");

        LiveService restarted = service(new FakeApi(), 20);
        List<Map<String, Object>> fixtures = (List<Map<String, Object>>) asMap(restarted.state()).get("fixtures");
        assertThat(fixtures).extracting(x -> x.get("id")).containsExactly("g1");
        assertThat(fixtures.get(0).get("saved")).isEqualTo(true);
        List<Map<String, Object>> snaps = (List<Map<String, Object>>) asMap(restarted.match("g1")).get("snapshots");
        assertThat(snaps).extracting(x -> x.get("period")).containsExactly("HT", "FT");
        assertThat((List<Map<String, Object>>) snaps.get(1).get("rows")).isNotEmpty();
    }

    @Test
    void replayOfAnUnknownGameSaysSo() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.parse("2026-11-21T15:00:00Z");
        odds("e2", ko, "Arsenal", "Chelsea");            // Arsenal isn't a saved team: no game
        odds("e3", ko, "Chelsea", "Leeds United");       // a game, but GOAL API doesn't list it that day
        LiveService live = service(api, 20);
        Assertions.assertThatThrownBy(() -> asMap(live.replay("nope")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("isn't matched");
        Assertions.assertThatThrownBy(() -> asMap(live.replay("e2")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("isn't matched");
        Assertions.assertThatThrownBy(() -> asMap(live.replay("e3")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Couldn't find this game on 2026-11-21");
    }

    @Test
    void aGameFinishedInTodaysListIsSavedAsItsResultWithoutBeingFollowedOrAnyCall() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofHours(3));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");   // the game, saved
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(finishedSpurs("g1", ko)));
        LiveService live = service(api, 20);
        live.loadFixtures(true);   // today's games (what the Football list shows scores from)
        assertThat(Db.first(store, "SELECT status || ' ' || home_goals || '-' || away_goals FROM games", rs -> rs.getString(1)))
                .contains("FINISHED 2-0");
        assertThat(api.callsTo("/statistics")).as("just the list: no stats call for it").isZero();
    }

    @Test
    void aFinishedGameGivesItsGameTheFinalScoreAndAGoalApiGameIsLinkedOnce() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(1));
        String date = LocalDate.ofInstant(ko, ZoneId.of("Europe/London")).toString();
        api.answers.put("/fixtures/date/" + date, data(finishedSpurs("g1", ko)));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        LiveService live = service(api, 20);
        asMap(live.replay("e1"));

        assertThat(Db.query(store, "SELECT source, source_id FROM game_sources ORDER BY source", rs -> rs.getString(1) + " " + rs.getString(2)))
                .containsExactly("goal g1", "odds e1");                            // one game, seen by both APIs
        assertThat(Db.first(store, "SELECT status || ' ' || home_goals || '-' || away_goals || ' HT ' || ht_home || '-' || ht_away "
                + "FROM games", rs -> rs.getString(1))).contains("FINISHED 2-0 HT 1-0");
        assertThat(Db.query(store, "SELECT source || ' ' || name || ' ' || team_id FROM team_names ORDER BY source, name", rs -> rs.getString(1)))
                .containsExactly("goal Ipswich 2", "goal Tottenham 1", "odds Ipswich Town 2", "odds Tottenham Hotspur 1");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fixtures = (List<Map<String, Object>>) asMap(live.state()).get("fixtures");
        assertThat(fixtures.get(0).get("eventId")).isEqualTo("e1");                // what the match page looks for
    }

    @Test
    void aGoalApiGameIsMatchedByItsTeamsGoalApiIdsWhenTheyAreKnown() {
        FakeApi api = new FakeApi();
        Db.update(store, "INSERT INTO goal_teams (goal_id, team_id) VALUES ('cSpurs', 1), ('cTown', 2)");
        Instant ko = Instant.now().minus(Duration.ofDays(1));
        String date = LocalDate.ofInstant(ko, ZoneId.of("Europe/London")).toString();
        Map<String, Object> f = new LinkedHashMap<>(finishedSpurs("g1", ko));
        f.put("homeTeamName", "Some Other Spelling");
        f.put("awayTeamName", "And Another");
        f.put("homeTeamId", "cSpurs");
        f.put("awayTeamId", "cTown");
        api.answers.put("/fixtures/date/" + date, data(f));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        service(api, 20).replay("e1");
        assertThat(Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'goal'", rs -> rs.getLong(1)))
                .isEqualTo(Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'odds'", rs -> rs.getLong(1)));
    }

    @Test
    void teamNamesMatchLoosely() {
        assertThat(TeamNames.similar("Tottenham Hotspur", "Tottenham")).isEqualTo(2);
        assertThat(TeamNames.similar("AFC Bournemouth", "Bournemouth")).isEqualTo(3);
        assertThat(TeamNames.similar("Manchester United", "Manchester City")).isEqualTo(1);
        assertThat(TeamNames.similar("Ipswich", "Leeds")).isEqualTo(0);
    }

    @Test
    void goalApiAndOddsApiNamesForTheSameTeamsMatch() {
        // GOAL API name, Odds API name: both teams together must score more than 3
        assertThat(TeamNames.similar("Sporting CP", "Sporting Lisbon") + TeamNames.similar("Manchester Utd", "Manchester United")).isGreaterThan(3);
        assertThat(TeamNames.similar("PSG", "Paris Saint Germain") + TeamNames.similar("AS Roma", "AS Roma")).isGreaterThan(3);
        assertThat(TeamNames.similar("Atl. Madrid", "Atl\u00e9tico Madrid")).isEqualTo(3);
        assertThat(TeamNames.similar("Atl. Madrid", "Atlu00e9tico Madrid")).isEqualTo(3);     // a name saved before the fix
        assertThat(TeamNames.similar("Bodo/Glimt", "Bod\u00f8/Glimt")).isEqualTo(3);
        assertThat(TeamNames.similar("Bodo/Glimt", "Bodu00f8/Glimt")).isEqualTo(3);
        assertThat(TeamNames.similar("Viking", "Viking FK")).isEqualTo(3);
        assertThat(TeamNames.similar("Club Brugge KV", "Club Brugge")).isEqualTo(3);
    }

    // ---------------------------------------------------------------- following from the match page

    @Test
    @SuppressWarnings("unchecked")
    void aGameFollowedDaysAheadIsTickedOnMatchDayWithOneCall() {
        FakeApi api = new FakeApi();
        // 3pm in 3 days (not "now + 3 days": just after midnight, an hour before kick-off would be the day before)
        ZoneId uk = ZoneId.of("Europe/London");
        Instant ko = LocalDate.now(uk).plusDays(3).atTime(15, 0).atZone(uk).toInstant();
        String ukDate = LocalDate.ofInstant(ko, ZoneId.of("Europe/London")).toString();
        api.answers.put("/fixtures/date/" + ukDate, data(fixture("g1", ko, "NOT_STARTED", false)));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        LiveService live = service(api, 20);

        Map<String, Object> st = asMap(live.follow("e1"));
        assertThat(api.calls).isEmpty();                                  // not match day yet: no calls
        assertThat((List<Map<String, Object>>) st.get("following")).singleElement()
                .satisfies(w -> assertThat(w).containsEntry("eventId", "e1").containsEntry("home", "Tottenham")
                        .containsEntry("tournament", "epl"));
        assertThat((List<Object>) st.get("tracked")).isEmpty();
        live.follow("e1");                                                // twice: still one
        assertThat((List<Object>) asMap(live.state()).get("following")).hasSize(1);

        LiveService restarted = service(api, 20);                         // kept after a restart
        restarted.resolveFollowing(ko.minus(Duration.ofHours(1)));        // match day
        assertThat(api.calls).containsExactly("/fixtures/date/" + ukDate);
        assertThat((List<Object>) asMap(restarted.state()).get("tracked")).containsExactly("g1");
        assertThat((List<Object>) asMap(restarted.state()).get("following")).isEmpty();
        restarted.resolveFollowing(ko.minus(Duration.ofMinutes(30)));
        assertThat(api.calls).hasSize(1);
    }

    @Test
    void followingAGameAfterKickOffRefreshesStraightAway() throws InterruptedException {
        // Coventry v Ipswich: ▶ pressed at 18', the saved game still said SCHEDULED, no Live card until the next refresh
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofMinutes(18));
        Map<String, Object> f = fixture("g1", ko, "LIVE", true);
        Map<String, Object> listed = fixture("g1", ko, "SCHEDULED", false);   // as listed before kick-off
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(listed));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");   // (the test's known teams)
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.follow("e1");                                    // no scheduled tick runs in the test: only follow's own
        waitFor(() -> api.callsTo("/statistics") == 1);
        assertThat(api.callsTo("/fixtures/date/")).isEqualTo(1);
        assertThat(asMap(live.match("g1")).get("stats")).isNotNull();
    }

    @Test
    @SuppressWarnings("unchecked")
    void unfollowForgetsAWaitingGameAndUnticksAListedOne() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().plus(Duration.ofDays(3));
        Instant soon = Instant.now().plus(Duration.ofHours(1));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        odds("e2", soon, "Chelsea", "Leeds United");
        LiveService live = service(api, 20);
        live.follow("e1");
        live.unfollow("e1");
        assertThat((List<Object>) asMap(live.state()).get("following")).isEmpty();

        Map<String, Object> f = fixture("g2", soon, "NOT_STARTED", false);
        f.put("homeTeamName", "Chelsea");
        f.put("awayTeamName", "Leeds");
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        live.loadFixtures(true);
        live.follow("e2");                                                // already listed: ticked straight away
        assertThat((List<Object>) asMap(live.state()).get("tracked")).containsExactly("g2");
        live.unfollow("e2");
        assertThat((List<Object>) asMap(live.state()).get("tracked")).isEmpty();
    }

    @Test
    void timelinePointsFromTheMinute() {
        Map<String, Object> f = new LinkedHashMap<>(Map.of("live", true, "status", "LIVE"));
        f.put("elapsed", "5");
        assertThat(MatchTimeline.pointFor(f)).isNull();
        f.put("elapsed", "12");
        assertThat(MatchTimeline.pointFor(f)).isNull();                     // no 10' window
        f.put("elapsed", "27");
        assertThat(MatchTimeline.pointFor(f)).isNull();                     // the first window is 30'
        f.put("elapsed", "30");
        assertThat(MatchTimeline.pointFor(f)).isEqualTo("30");
        f.put("elapsed", "50");
        assertThat(MatchTimeline.pointFor(f)).isNull();                     // HT comes from the first-half stats
        f.put("elapsed", "65");
        assertThat(MatchTimeline.pointFor(f)).isEqualTo("60");
        f.put("elapsed", "88");
        assertThat(MatchTimeline.pointFor(f)).isEqualTo("80");
    }

    @Test
    @SuppressWarnings("unchecked")
    void aLiveGameSavesTheTimelinePointItHasReachedOnce() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(30)), "LIVE", true);   // 30'
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        waitFor(() -> api.callsTo("/statistics") == 1);
        waitFor(() -> !((List<?>) asMap(live.match("g1")).get("snapshots")).isEmpty());

        List<Map<String, Object>> snaps = (List<Map<String, Object>>) asMap(live.match("g1")).get("snapshots");
        assertThat(snaps).extracting(x -> x.get("period")).containsExactly("30");
        assertThat(snaps.get(0).get("homeScore")).isEqualTo("1");
        assertThat((List<Object>) snaps.get(0).get("rows")).isNotEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void aGamePickedUpLateDoesntSaveTheBetWindowsItHadAlreadyPassed() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(100)), "LIVE", true);
        f.put("matchMinute", "88");
        f.put("matchElapsed", "88");
        f.put("matchPeriod", "SECOND_HALF");
        f.put("homeTeamHalftimeScore", "1");
        f.put("awayTeamHalftimeScore", "0");
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());   // has a first-half block: HT could be saved
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));                                     // picked up at 88'
        waitFor(() -> api.callsTo("/statistics") == 1);
        waitFor(() -> asMap(live.match("g1")).get("stats") != null);

        // its stats are the latest (LIVE), but HT and 80' weren't reached while it was followed: not saved
        assertThat((List<Object>) asMap(live.match("g1")).get("snapshots")).isEmpty();
        assertThat(live.followedBy("g1", "80")).isFalse();
        assertThat(live.followedBy("g1", "HT")).isFalse();
    }

    @Test
    void aBetWindowIsStillSavedIfTheGameWasPickedUpJustAfterIt() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(40)), "LIVE", true);
        f.put("matchElapsed", "33");                                    // a refresh can come a few minutes late
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        live.track(List.of("g1"));
        assertThat(live.followedBy("g1", "30")).isTrue();
        assertThat(live.followedBy("g1", "60")).isTrue();
        assertThat(live.followedBy("g1", "HT")).isTrue();
    }

    @Test
    @SuppressWarnings("unchecked")
    void postMatchLoadsEveryFinishedGameWithOneListCallPerDayAndSkipsOnesAlreadyLoaded() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        String date = LocalDate.ofInstant(ko, ZoneId.of("Europe/London")).toString();
        Map<String, Object> other = new LinkedHashMap<>(finishedSpurs("g2", ko));
        other.put("homeTeamName", "Chelsea");
        other.put("awayTeamName", "Leeds");
        api.answers.put("/fixtures/date/" + date, data(finishedSpurs("g1", ko), other));
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        api.answers.put("/fixtures/g2/statistics", statsWithHalves());
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        odds("e2", ko, "Chelsea", "Leeds United");
        odds("e3", ko, "Arsenal", "Everton");                         // teams not saved: no game
        LiveService live = service(api, 20);
        List<Map<String, Object>> games = List.of(
                Map.of("eventId", "e1", "home", "Tottenham Hotspur", "away", "Ipswich Town"),
                Map.of("eventId", "e2", "home", "Chelsea", "away", "Leeds United"),
                Map.of("eventId", "e3", "home", "Arsenal", "away", "Everton"),
                Map.of("eventId", "nope", "home", "A", "away", "B"));

        Map<String, Object> out = asMap(live.postMatch(games));

        assertThat(api.callsTo("/fixtures/date/")).isEqualTo(1);       // one list call for the day
        assertThat(api.callsTo("/statistics")).isEqualTo(2);           // one stats call per game found
        assertThat(out).containsEntry("loaded", 2).containsEntry("calls", 3);
        assertThat((List<String>) out.get("missing")).containsExactly("Arsenal v Everton", "A v B");
        assertThat((List<Map<String, Object>>) asMap(live.match("g1")).get("snapshots")).extracting(x -> x.get("period"))
                .containsExactly("HT", "FT");
        assertThat((List<Object>) asMap(live.state()).get("tracked")).isEmpty();   // loaded, not followed

        Map<String, Object> again = asMap(live.postMatch(games.subList(0, 1)));
        assertThat(again).containsEntry("loaded", 0).containsEntry("skipped", 1);
        assertThat(api.callsTo("/statistics")).isEqualTo(2);           // no second stats call
    }

    @Test
    void aGameBeingPlayedIsLiveEvenIfMatchLiveStillSaysNo() {
        Map<String, Object> kickedOff = new HashMap<>(Map.of(
                "matchStatus", "LIVE", "matchLive", "0", "matchPeriod", "FIRST_HALF", "matchMinute", "1"));
        assertThat(GoalData.summary(kickedOff, "england_league1").get("live")).isEqualTo(true);
        assertThat(GoalData.playing(Map.of("matchStatus", "FINISHED", "matchPeriod", "FINISHED"))).isFalse();
        assertThat(GoalData.playing(Map.of("matchStatus", "SCHEDULED", "matchPeriod", "null"))).isFalse();
        assertThat(GoalData.playing(Map.of("matchStatus", "HALF_TIME", "matchPeriod", "HALF_TIME"))).isTrue();
    }

    // ---------------------------------------------------------------- Steward: whole matches and learnt refreshes

    /** A Steward with this many GOAL API calls left today, counting the fake's calls and watching the live service. */
    private static Steward steward(FakeApi api, LiveService live, long left, MemoryAllowanceStore saved) {
        Steward steward = steward(api, left, saved);
        live.setSteward(steward);
        return steward;
    }

    /** The same, before the live service is made (for one whose GoalEndpoints it runs). */
    static Steward steward(FakeApi api, long left, MemoryAllowanceStore saved) {
        Steward steward = new Steward(List.of(new GoalApiAllowance()), saved);
        steward.hooks().said(GoalApiAllowance.NAME, left, 1000L, null);
        api.steward = steward;
        return steward;
    }

    @Test
    void followingAGameFirstChecksAWholeMatchFitsToday() {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        steward(api, live, 90, new MemoryAllowanceStore());          // 90 left, 50 kept spare: 40 for normal work

        var cost = live.matchCost();     // 3 calls a refresh (scores, stats, commentary), every 5 min for 2 hours (24)
        assertThat(cost.each()).isEqualTo(72);
        assertThat(live.state().matchCost()).isEqualTo(cost);      // the live page's "N more today"

        assertThat(cost.left()).isEqualTo(40);
        assertThat(cost.more()).isZero();
        int before = api.calls.size();
        Assertions.assertThatThrownBy(() -> live.track(List.of("g1"))).isInstanceOf(IllegalStateException.class)
                .hasMessage("A full match needs about 72 GOAL API calls, 40 left today");
        assertThat(api.calls).hasSize(before);                      // nothing spent on a match that can't be finished

        // learnt: 3 real refreshes of one game cost 4 calls each, so a match (24 refreshes) is about 96, not 4
        MemoryAllowanceStore learnt = new MemoryAllowanceStore();
        for (int i = 0; i < 3; i++) {
            learnt.recordRun(GoalApiAllowance.NAME, "live-refresh", LiveRefresh.settings(5, true, 1), 4, Instant.now());
        }
        steward(api, live, 900, learnt);                              // 850 above the spare
        var now = live.matchCost();
        assertThat(now.each()).as("a whole match, not one refresh").isEqualTo(96);
        assertThat(now.more()).isEqualTo(8);                        // 850 / 96: "about 96 calls · 8 more today"
    }

    @Test
    void eachLiveRefreshIsAStewardRunSoItsRealCostIsLearntUnderItsSettings() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        api.answers.put("/fixtures/date/" + f.get("matchDate"), data(f));
        api.answers.put("/fixtures/g1/statistics", statsBody());
        MemoryAllowanceStore saved = new MemoryAllowanceStore();
        Steward steward = steward(api, 900, saved);                  // the same Steward runs the endpoints (line-ups)
        LiveService live = service(api, 20, steward);
        live.setSteward(steward);
        live.loadFixtures(true);
        int before = api.calls.size();

        live.track(List.of("g1"));
        String settings = "every 5 min, commentary, 1 game";         // what a refresh's cost depends on
        waitFor(() -> !saved.recentRuns(GoalApiAllowance.NAME, "live-refresh", settings, 10).isEmpty());
        assertThat(api.callsTo("/lineups")).as("its once-a-game line-ups, inside the refresh").isEqualTo(1);
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "live-refresh", settings, 10))
                .containsExactly((long) (api.calls.size() - before));   // every call the refresh made, line-ups included
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.lineups", "", 10)).as("and each in its own run").containsExactly(1L);
    }

    @Test
    void postMatchAndHighlightsAreStewardRunsSoTheirRealCostIsLearnt() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        long game = Db.first(store, "SELECT game_id FROM game_sources WHERE source = 'odds'", rs -> rs.getLong(1)).orElseThrow();
        Db.update(store, "UPDATE games SET status = 'FINISHED', home_goals = 2, away_goals = 0, ht_home = 1, ht_away = 0 WHERE id = ?", game);
        new GameRepository(store).alsoKnownAs(game, GameRepository.GOAL, "g1");
        api.answers.put("/fixtures/g1/statistics", statsWithHalves());
        api.answers.put("/videos/match/g1", JsonMaps.parse("{\"data\":[{\"url\":\"https://www.youtube.com/embed/abc\",\"title\":\"Highlights\"}]}"));
        MemoryAllowanceStore saved = new MemoryAllowanceStore();
        Steward steward = steward(api, 900, saved);
        LiveService live = service(api, 20, steward);
        live.setSteward(steward);

        live.replay("e1", false, false);
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "post-match", "stats", 10)).as("its stats: 1 call").containsExactly(1L);
        live.highlights("g1", true);
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.highlights", "", 10)).as("1 call, through its endpoint").containsExactly(1L);
        live.highlights("g1", true);
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.highlights", "", 10)).as("kept: no call, no run").hasSize(1);
    }

    @Test
    void fetchLineUpsIsAStewardRun() {
        FakeApi api = new FakeApi();
        MemoryAllowanceStore saved = new MemoryAllowanceStore();
        LiveService live = service(api, 5, steward(api, 900, saved));
        long soon = new GameRepository(store).link(GameRepository.GOAL, "fxSoon", "PL",
                Instant.now().plus(Duration.ofMinutes(30)).toString(), 3L, 4L).orElseThrow();
        live.fetchLineups(soon);
        assertThat(saved.recentRuns(GoalApiAllowance.NAME, "GoalEndpoints.lineups", "", 10)).as("its 1 call, through its endpoint").containsExactly(1L);
    }

    @Test
    void postMatchThatDoesntFitIsRefused() {
        FakeApi api = new FakeApi();
        Instant ko = Instant.now().minus(Duration.ofDays(2));
        odds("e1", ko, "Tottenham Hotspur", "Ipswich Town");
        LiveService live = service(api, 20);
        steward(api, live, 52, new MemoryAllowanceStore());          // 2 above the 50 kept spare: 5 calls won't fit
        assertThatThrownBy(() -> live.replay("e1", true, true)).isInstanceOf(Steward.Refused.class);
        assertThat(api.calls).as("nothing sent").isEmpty();
    }

    @Test
    void liveRefreshingPausesAtStewardsReserve() throws InterruptedException {
        FakeApi api = new FakeApi();
        Map<String, Object> f = fixture("g1", Instant.now().minus(Duration.ofMinutes(20)), "LIVE", true);
        api.answers.put("/leagues/" + LEAGUE + "/fixtures", data(f));
        LiveService live = service(api, 20);
        live.loadFixtures(true);
        Steward steward = steward(api, live, 900, new MemoryAllowanceStore());
        live.track(List.of("g1"));
        waitFor(() -> asMap(live.state()).get("lastRefresh") != null);

        steward.hooks().said(GoalApiAllowance.NAME, 51L, 1000L, null);       // 51 left: a refresh's 2 calls would dip into the 50
        live.lastRefresh = null;                                    // due again
        int before = api.calls.size();
        live.tick();
        assertThat(api.calls).hasSize(before);
        assertThat(asMap(live.state()).get("warning")).isEqualTo("Paused: only 51 GOAL API calls left today (keeping 50 spare).");
    }
}
