package io.github.freid001.sportsbettingassistant.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.StatsJson;

/** Answers saved into tables (in football-data.org's shapes, which GoalStats builds) and read back as the pages use them. */
class FootballRepositoryTest {

    private static final String ARSENAL = "{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\",\"tla\":\"ARS\",\"crest\":\"a.png\"}";
    private static final String SPURS = "{\"id\":73,\"name\":\"Tottenham Hotspur FC\",\"shortName\":\"Tottenham\",\"tla\":\"TOT\",\"crest\":\"t.png\"}";

    @TempDir
    Path tmp;
    Store store;
    FootballRepository tables;

    @BeforeEach
    void open() {
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
    }

    @AfterEach
    void close() {
        store.close();
    }

    private static String result(long id, String status, String date, String home, String away, Integer hg, Integer ag) {
        return "{\"id\":" + id + ",\"status\":\"" + status + "\",\"utcDate\":\"" + date + "\",\"stage\":\"REGULAR_SEASON\","
                + "\"matchday\":3,\"homeTeam\":" + home + ",\"awayTeam\":" + away + ",\"referees\":[{\"name\":\"X\"}],"
                + "\"score\":{\"fullTime\":{\"home\":" + hg + ",\"away\":" + ag + "},\"halfTime\":{\"home\":0,\"away\":0}}}";
    }

    /** Our id for the game GOAL API numbers apiId (games have ids of their own). */
    private long gameId(long apiId) {
        return new GameRepository(store).game(GameRepository.GOAL_NUMBER, String.valueOf(apiId)).orElseThrow();
    }

    @Test
    void finishedGamesSavedFinishedAndWhoPlaysSoonComeFromTheSavedGames() {
        String comp = "{\"competition\":{\"name\":\"Premier League\",\"type\":\"LEAGUE\"},\"matches\":[";
        String soon = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.SECONDS).toString();
        String later = Instant.now().plus(Duration.ofDays(40)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "FINISHED", comp + result(1, "FINISHED", "2026-11-01T15:00:00Z", ARSENAL, SPURS, 2, 1) + ","
                + result(2, "FINISHED", "2026-11-08T15:00:00Z", SPURS, ARSENAL, 0, 0) + "]}");
        tables.saveMatches("PL", "SCHEDULED", comp + result(3, "TIMED", soon, ARSENAL, SPURS, null, null) + "]}");
        tables.saveMatches("EL1", "SCHEDULED", comp + result(4, "TIMED", later, ARSENAL, SPURS, null, null) + "]}");

        assertThat(tables.finishedGames("PL")).isEqualTo(2);
        assertThat(tables.finishedGames("EL1")).isZero();
        assertThat(tables.savedFinished(1)).isTrue();
        assertThat(tables.savedFinished(3)).as("scheduled, not finished").isFalse();
        assertThat(tables.savedFinished(99)).as("not saved").isFalse();
        assertThat(tables.competitionsPlayingWithin(30)).containsExactly("PL");   // EL1's game is 40 days away
        assertThat(tables.competitionsPlayingWithin(60)).containsExactly("EL1", "PL");
    }

    @Test
    void aResultCanBecomeAFixtureAndBackAndIsStoredOnce() {
        String comp = "{\"competition\":{\"name\":\"Premier League\",\"type\":\"LEAGUE\"},\"matches\":[";
        tables.saveMatches("PL", "SCHEDULED", comp + result(1, "TIMED", "2026-11-22T16:30:00Z", ARSENAL, SPURS, null, null) + "]}");
        assertThat(StatsJson.matchesJson(tables, "PL", "SCHEDULED").orElseThrow()).contains("\"id\":" + gameId(1));
        assertThat(StatsJson.matchesJson(tables, "PL", "FINISHED")).isEmpty();   // never fetched

        tables.saveMatches("PL", "FINISHED", comp + result(1, "FINISHED", "2026-11-22T16:30:00Z", ARSENAL, SPURS, 2, 1) + "]}");
        assertThat(StatsJson.matchesJson(tables, "PL", "SCHEDULED").orElseThrow()).isEqualTo("{\"matches\":[]}");
        String done = StatsJson.matchesJson(tables, "PL", "FINISHED").orElseThrow();
        assertThat(done).contains("\"fullTime\":{\"home\":2,\"away\":1}").contains("\"matchday\":3").doesNotContain("referees");
        assertThat(Db.query(store, "SELECT COUNT(*) FROM games", rs -> rs.getLong(1))).containsExactly(1L);
        assertThat(StatsJson.teamResults(tables, 73).orElseThrow()).contains("\"id\":" + gameId(1));
    }

    @Test
    void crestsAndCountriesComeFromTheTeamsList() {
        tables.saveTeams("PL", "{\"teams\":[" + ARSENAL.replace("}", ",\"area\":{\"name\":\"England\"}}") + ","
                + "{\"id\":5,\"name\":\"FC Bayern München\",\"area\":{\"name\":\"Germany\"}},{\"name\":\"no id\"}]}");
        assertThat(tables.countries("PL")).containsExactlyInAnyOrder("England", "Germany");
        assertThat(StatsJson.teamsJson(tables, "PL").orElseThrow()).startsWith("{\"teams\":[{\"id\":57,\"name\":\"Arsenal FC\"")
                .contains("\"name\":\"FC Bayern München\"");
        assertThat(StatsJson.teamsJson(tables, "CL")).isEmpty();

        // A results answer without a country or crest doesn't wipe what the teams list gave
        tables.saveMatches("PL", "FINISHED", "{\"matches\":[" + result(2, "FINISHED", "2026-10-01T15:00:00Z",
                "{\"id\":57,\"name\":\"Arsenal FC\"}", SPURS, 1, 1) + "]}");
        assertThat(StatsJson.teamsJson(tables, "PL").orElseThrow()).contains("\"crest\":\"a.png\"").contains("\"area\":{\"name\":\"England\"}");
        assertThat(tables.teamsPlayingIn("PL")).extracting(t -> t.get("name")).containsExactly("Arsenal FC", "Tottenham Hotspur FC");
    }

    @Test
    void scorersAreReplacedOnEachRefreshAndListedMostGoalsFirst() {
        tables.saveScorers("PL", "{\"competition\":{\"name\":\"Premier League\"},\"scorers\":["
                + "{\"player\":{\"id\":1,\"name\":\"Saka\"},\"team\":" + ARSENAL + ",\"goals\":4,\"assists\":null},"
                + "{\"player\":{\"id\":2,\"name\":\"Haaland\",\"position\":\"Attacker\"},\"team\":{\"id\":65,\"name\":\"Man City\"},\"goals\":9},"
                + "{\"player\":{\"id\":4,\"name\":\"Rice\",\"position\":null,\"section\":\"Central Midfield\"},\"team\":" + ARSENAL + ",\"goals\":1},"
                + "{\"player\":{\"name\":\"no id\"}}]}");
        String json = StatsJson.scorersJson(tables, "PL").orElseThrow();
        assertThat(json.indexOf("Haaland")).isLessThan(json.indexOf("Saka"));
        assertThat(json).contains("\"competition\":{\"code\":\"PL\",\"name\":\"Premier League\"}").contains("\"assists\":null")
                .contains("\"name\":\"Haaland\",\"position\":\"Attacker\"").contains("\"name\":\"Rice\",\"position\":\"Central Midfield\"").contains("\"name\":\"Saka\",\"position\":null");

        tables.saveScorers("PL", "{\"scorers\":[{\"player\":{\"id\":3,\"name\":\"Isak\"},\"team\":{\"id\":64},\"goals\":2}]}");
        assertThat(StatsJson.scorersJson(tables, "PL").orElseThrow()).contains("Isak").doesNotContain("Haaland");
        assertThat(StatsJson.scorersJson(tables, "CL")).isEmpty();
    }


    @Test
    void headToHeadKeepsTheTotalsAndLastMeetingsApartFromThisSeasonsMatches() {
        // this season's Arsenal v Spurs is game 9; head to head is its teams' past meetings
        Db.update(store, "INSERT INTO teams (id, name, short_name) VALUES (57, 'Arsenal FC', 'Arsenal'), (73, 'Tottenham Hotspur FC', 'Tottenham')");
        Db.update(store, "INSERT INTO games (id, competition, kickoff_at, home_team_id, away_team_id) VALUES (9, 'PL', '2026-11-29T15:00:00Z', 57, 73)");
        assertThat(tables.headToHeadSavedAt(9)).isEmpty();
        assertThat(StatsJson.headToHeadJson(tables, 9)).isEmpty();
        tables.saveHeadToHead(9, "{\"aggregates\":{\"numberOfMatches\":2,\"totalGoals\":5},\"matches\":["
                + result(100, "FINISHED", "2025-03-01T15:00:00Z", ARSENAL, SPURS, 2, 2) + ","
                + result(101, "FINISHED", "2024-09-15T15:00:00Z", SPURS, ARSENAL, 0, 1) + "]}");

        String json = StatsJson.headToHeadJson(tables, 9).orElseThrow();
        assertThat(json).startsWith("{\"aggregates\":{\"numberOfMatches\":2,\"totalGoals\":5}")
                .contains("{\"utcDate\":\"2025-03-01T15:00:00Z\",\"status\":\"FINISHED\",\"competition\":{\"name\":null},"
                        + "\"homeTeam\":{\"name\":\"Arsenal\",\"id\":57},\"awayTeam\":{\"name\":\"Tottenham\",\"id\":73},"
                        + "\"score\":{\"fullTime\":{\"home\":2,\"away\":2}}}")
                .contains("\"homeTeam\":{\"name\":\"Tottenham\",\"id\":73},\"awayTeam\":{\"name\":\"Arsenal\",\"id\":57}");   // the other way round
        assertThat(tables.headToHeadSavedAt(9)).isPresent();
        assertThat(StatsJson.teamResults(tables, 57)).isEmpty();   // old meetings don't count towards current form

        tables.saveHeadToHead(9, "{\"aggregates\":{\"numberOfMatches\":0}}");   // refreshed: replaced
        assertThat(StatsJson.headToHeadJson(tables, 9).orElseThrow()).contains("\"matches\":[]");
    }

    @Test
    void leagueTableIncludesGroupGamesButNotKnockouts() {
        tables.saveMatches("CL", "FINISHED", "{\"matches\":["
                + result(1, "FINISHED", "2026-09-17T19:00:00Z", ARSENAL, SPURS, 1, 0).replace("REGULAR_SEASON", "LEAGUE_STAGE") + ","
                + result(2, "FINISHED", "2027-03-10T19:00:00Z", SPURS, ARSENAL, 4, 0).replace("REGULAR_SEASON", "LAST_16") + "]}");
        String table = StatsJson.standingsJson(tables, "CL").orElseThrow();
        assertThat(table).contains("\"position\":1,\"team\":{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\"},"
                + "\"playedGames\":1,\"won\":1,\"draw\":0,\"lost\":0,\"points\":3,\"goalsFor\":1,\"goalsAgainst\":0,\"goalDifference\":1}");
        assertThat(StatsJson.standingsJson(tables, "BL1")).isEmpty();
    }

    @Test
    void aWorkedOutTableAndACompetitionsResultsAreThisSeasonsOnly() {
        // spec 001: last season's games are saved for the goals model, but never count in this season's table
        tables.saveMatches("PL", "FINISHED", "{\"matches\":["
                + result(1, "FINISHED", "2026-04-12T15:00:00Z", SPURS, ARSENAL, 5, 0) + ","      // last season (2025/2026)
                + result(2, "FINISHED", "2026-09-20T15:00:00Z", ARSENAL, SPURS, 2, 1) + "]}");    // this season
        String table = StatsJson.standingsJson(tables, "PL").orElseThrow();
        assertThat(table).contains("\"team\":{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":\"Arsenal\"},"
                + "\"playedGames\":1,\"won\":1");
        assertThat(table).doesNotContain("\"goalsFor\":5");
        assertThat(StatsJson.matchesJson(tables, "PL", "FINISHED").orElseThrow()).contains("2026-09-20").doesNotContain("2026-04-12");
    }

    @Test
    void outOfSeasonTheTableIsTheLastSeasonPlayed() {
        tables.saveMatches("PL", "FINISHED", "{\"matches\":["
                + result(1, "FINISHED", "2026-04-12T15:00:00Z", SPURS, ARSENAL, 5, 0) + "]}");
        assertThat(StatsJson.standingsJson(tables, "PL").orElseThrow()).contains("\"goalsFor\":5");
    }

    @Test
    void aTeamsResultsGoBackFurtherThan30Games() {
        // spec 001: the goals model takes every game from the last year (up to 120), not the last 30
        StringBuilder games = new StringBuilder("{\"matches\":[");
        for (int i = 1; i <= 45; i++) {
            games.append(i > 1 ? "," : "").append(result(100 + i, "FINISHED",
                    Instant.parse("2026-01-01T15:00:00Z").plusSeconds(86400L * 7 * i).toString(), ARSENAL, SPURS, 1, 0));
        }
        tables.saveMatches("PL", "FINISHED", games.append("]}").toString());
        String json = StatsJson.teamResults(tables, 57).orElseThrow();
        assertThat(json.split("\"status\":\"FINISHED\"", -1).length - 1).isEqualTo(45);
    }
}
