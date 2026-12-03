package io.github.freid001.sportsbettingassistant.repository;

import static org.assertj.core.api.Assertions.assertThat;
import org.springframework.dao.DataAccessException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.AppSchema;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.support.Db;

/** The one database file: the tables, the SQL helpers, refresh times, calls left, and housekeeping. */
class StoreTest {

    @TempDir
    Path tmp;

    /** A database the old way (before Flyway): the AppSchema only, no Flyway files. */
    private static Store legacy(Path file, BettingSchema schema) {
        return new Store(file, schema, null);
    }

    private Store open() {
        return new Store(tmp.resolve("data/test.db"), new BettingSchema());
    }

    @Test
    void allTablesAreCreatedInANewFile() {
        try (Store s = open()) {
            assertThat(Db.query(s, "SELECT name FROM sqlite_master WHERE type = 'table' ORDER BY name", rs -> rs.getString(1)))
                    .contains("teams", "games", "game_sources", "team_names", "players", "player_sources", "team_players",
                            "player_season_stats", "scorers", "head_to_head", "odds_events",
                            "odds_prices", "live_state", "live_points", "live_point_stats", "live_events", "favourites", "refreshes", "api_usage")
                    .contains("setting_values", "bookmakers", "head_to_head_games", "odds_fetch_markets", "odds_live_prices", "prediction_numbers", "prediction_bets",
                            "prediction_lines")
                    .doesNotContain("saved", "matches", "squads", "live_games", "live_snapshots");
            assertThat(s.file()).isEqualTo(tmp.resolve("data/test.db"));
        }
        assertThat(tmp.resolve("data/test.db")).exists();
    }

    @Test
    void anOlderDatabaseGetsTheNewColumns() throws Exception {
        Files.createDirectories(tmp.resolve("data"));
        try (Connection c = DriverManager.getConnection("jdbc:sqlite:" + tmp.resolve("data/test.db"));
             Statement st = c.createStatement()) {
            // scorers as it was before "position" was added
            st.execute("CREATE TABLE scorers (competition TEXT NOT NULL, player_id INTEGER NOT NULL, player TEXT, team_id INTEGER, "
                    + "goals INTEGER, assists INTEGER, penalties INTEGER, games INTEGER, PRIMARY KEY (competition, player_id))");
        }
        // (schema 1 only: schema 3 replaces scorers)
        try (Store s = legacy(tmp.resolve("data/test.db"), new BettingSchema(List.of()))) {
            assertThat(Db.query(s, "SELECT name FROM pragma_table_info('scorers')", rs -> rs.getString(1))).contains("position");
        }
        try (Store s = legacy(tmp.resolve("data/test.db"), new BettingSchema(List.of()))) {   // again: already there, no error
            assertThat(Db.query(s, "SELECT name FROM pragma_table_info('scorers')", rs -> rs.getString(1))).contains("position");
        }
    }

    @Test
    void sqlHelpersReadWriteAndRollBackOnFailure() {
        try (Store s = open()) {
            Db.update(s, "INSERT INTO teams (id, name, short_name) VALUES (?, ?, ?)", 57, "Arsenal FC", null);
            assertThat(Db.query(s, "SELECT name FROM teams WHERE id = ?", rs -> rs.getString(1), 57)).containsExactly("Arsenal FC");
            assertThat(Db.first(s, "SELECT short_name FROM teams WHERE id = ?", rs -> rs.getString(1), 57)).isEmpty();   // null value
            assertThat(Db.first(s, "SELECT name FROM teams WHERE id = ?", rs -> rs.getString(1), 1)).isEmpty();          // no row

            assertThatThrownBy(() -> s.transaction(() -> {
                Db.update(s, "INSERT INTO teams (id, name) VALUES (?, ?)", 61, "Chelsea FC");
                s.transaction(() -> Db.update(s, "INSERT INTO teams (id, name) VALUES (?, ?)", 65, "Man City"));   // nested
                throw new IllegalStateException("stop");
            })).hasMessage("stop");
            assertThat(Db.query(s, "SELECT id FROM teams ORDER BY id", rs -> rs.getLong(1))).containsExactly(57L);   // all rolled back

            s.transaction(() -> Db.update(s, "INSERT INTO teams (id, name) VALUES (?, ?)", 61, "Chelsea FC"));
            assertThat(Db.query(s, "SELECT id FROM teams ORDER BY id", rs -> rs.getLong(1))).containsExactly(57L, 61L);
            assertThatThrownBy(() -> Db.update(s, "INSERT INTO nowhere VALUES (1)")).isInstanceOf(DataAccessException.class).hasMessageContaining("no such table");
        }
    }

    @Test
    void trueFalseAreNumbersAndTimesAreIsoText() {
        try (Store s = open()) {
            Instant when = Instant.parse("2026-11-19T12:00:00Z");
            Db.update(s, "INSERT INTO live_state (game_id, live, updated_at, ticked) VALUES (?, ?, ?, ?)", 1, true, null, null);
            s.markRefreshed("x", when);
            assertThat(Db.first(s, "SELECT live FROM live_state", rs -> rs.getInt(1))).contains(1);
            assertThat(Db.first(s, "SELECT finished_at FROM refreshes WHERE name = 'x'", rs -> rs.getString(1))).contains("2026-11-19T12:00:00Z");
            assertThat(s.refreshedAt("x")).contains(when);
            assertThat(Db.first(s, "SELECT ticked FROM live_state", rs -> Store.longOrNull(rs, "ticked"))).isEmpty();
            assertThat(Db.first(s, "SELECT ticked FROM live_state", rs -> Store.doubleOrNull(rs, "ticked"))).isEmpty();
        }
        assertThat(Store.instant("1795823756484")).isEqualTo(Instant.ofEpochMilli(1795823756484L));   // (before schema 7)
    }

    @Test
    void schema7KeepsRefreshTimesAndFavouritesAsTeams() {
        Path db = tmp.resolve("data/test.db");
        List<AppSchema.Migration> upTo6 = BettingSchema.MIGRATIONS.subList(0, 5);
        try (Store s = legacy(db, new BettingSchema(upTo6))) {
            Db.update(s, "INSERT INTO refreshes (name, finished_at) VALUES ('x', 1795823756484)");
            Db.update(s, "INSERT INTO teams (id, name, short_name) VALUES (7, 'Tottenham Hotspur', 'Tottenham')");
            Db.update(s, "INSERT INTO favourites (position, name, short_name) VALUES (0, 'Tottenham', 'Tottenham'), (1, 'Wales', 'Wales')");
            Db.update(s, "INSERT INTO standings (competition, team_id, team_name, position) VALUES ('PL', 8, 'Ipswich Town', 1)");
        }
        try (Store s = new Store(db, new BettingSchema())) {
            assertThat(s.refreshedAt("x")).contains(Instant.ofEpochMilli(1795823756484L));
            assertThat(Db.query(s, "SELECT COALESCE(team_id, name) FROM favourites ORDER BY position", rs -> rs.getString(1)))
                    .containsExactly("7", "Wales");
            assertThat(Db.first(s, "SELECT name FROM teams WHERE id = 8", rs -> rs.getString(1))).contains("Ipswich Town");
            assertThat(Db.query(s, "SELECT name FROM pragma_table_info('standings')", rs -> rs.getString(1))).doesNotContain("team_name");
        }
    }

    @Test
    void refreshTimesAndCallsLeftSurviveARestart() {
        Instant when = Instant.parse("2026-11-19T12:00:00Z");
        try (Store s = open()) {
            assertThat(s.refreshedAt("stats")).isEmpty();
            s.markRefreshed("stats", when);
            s.markRefreshed("stats", when.plusSeconds(60));
            s.saveUsage("goal-api", Map.of("limit", "1000", "remaining", "973", "reset", "1795132800", "checkedAt", "now"));
        }
        try (Store s = open()) {
            assertThat(s.refreshedAt("stats")).contains(when.plusSeconds(60));
            assertThat(s.usage("goal-api").orElseThrow()).containsEntry("remaining", "973").containsEntry("limit", "1000");
            assertThat(s.usage("odds-api")).isEmpty();
        }
    }

    // ---------------------------------------------------------------- schema versions

    private static AppSchema.Migration sql(String script) {
        return () -> script;
    }

    private static int version(Store s) {
        return Db.first(s, "PRAGMA user_version", rs -> rs.getInt(1)).orElse(-1);
    }

    @Test
    void aNewFileGetsItsTablesFromFlywayWithNoBackup() {
        try (Store s = open()) {
            assertThat(Db.query(s, "SELECT version FROM flyway_app_history WHERE success = 1 AND type = 'SQL'", rs -> rs.getString(1)))
                    .containsExactly("1");
            assertThat(version(s)).as("the old way's version: not used").isZero();
        }
        try (Store s = open()) {   // again: nothing re-runs
            assertThat(Db.query(s, "SELECT version FROM flyway_app_history WHERE type = 'SQL'", rs -> rs.getString(1))).containsExactly("1");
        }
        assertThat(tmp.resolve("data").toFile().list()).noneMatch(n -> n.contains("before-"));
    }

    @Test
    void aDatabaseAtTheLastVersionBeforeFlywayCarriesOnWithItsData() {
        Path db = tmp.resolve("data/test.db");
        try (Store s = legacy(db, new BettingSchema(BettingSchema.MIGRATIONS))) {   // version 10, the old way
            Db.update(s, "INSERT INTO teams (id, name) VALUES (7, 'Tottenham Hotspur')");
            assertThat(version(s)).isEqualTo(BettingSchema.currentVersion());
        }
        try (Store s = open()) {   // the app now: Flyway takes over, nothing lost, V1 finds it all there
            assertThat(Db.first(s, "SELECT name FROM teams WHERE id = 7", rs -> rs.getString(1))).contains("Tottenham Hotspur");
            assertThat(Db.query(s, "SELECT version FROM flyway_app_history WHERE success = 1 AND type = 'SQL'", rs -> rs.getString(1)))
                    .containsExactly("1");
            assertThat(version(s)).isEqualTo(BettingSchema.currentVersion());
        }
        assertThat(tmp.resolve("data/test.before-update.db")).as("a copy before Flyway's first run").exists();
    }

    @Test
    void flywaysV1IsTheSameSchemaAsTheOldWaysLastVersion() {
        try (Store flyway = open(); Store old = legacy(tmp.resolve("old.db"), new BettingSchema(BettingSchema.MIGRATIONS))) {
            String q = "SELECT m.name || '.' || p.name || ':' || p.type FROM sqlite_master m, pragma_table_info(m.name) p "
                    + "WHERE m.type = 'table' AND m.name NOT LIKE 'flyway_%' ORDER BY 1";
            assertThat(Db.query(flyway, q, rs -> rs.getString(1))).containsExactlyElementsOf(Db.query(old, q, rs -> rs.getString(1)));
        }
    }

    @Test
    void migrationsRunOnceInOrderAfterABackupOfTheOldFile() {
        Path db = tmp.resolve("data/test.db");
        try (Store s = legacy(db, new BettingSchema(List.of()))) {   // schema 1, with some data
            Db.update(s, "INSERT INTO settings (name, value) VALUES ('theme', 'black')");
        }
        var steps = List.of(
                sql("CREATE TABLE games (id INTEGER PRIMARY KEY, name TEXT); INSERT INTO games VALUES (1, 'a')"),
                sql("ALTER TABLE games ADD COLUMN kickoff_at TEXT; UPDATE games SET kickoff_at = 'k'"));
        try (Store s = legacy(db, new BettingSchema(steps))) {
            assertThat(version(s)).isEqualTo(3);
            assertThat(Db.first(s, "SELECT name || kickoff_at FROM games", rs -> rs.getString(1))).contains("ak");
        }
        try (Store s = legacy(db, new BettingSchema(steps))) {   // again: nothing re-runs (CREATE TABLE games would fail)
            assertThat(version(s)).isEqualTo(3);
        }
        Path backup = tmp.resolve("data/test.before-schema-2.db");
        assertThat(backup).exists();
        try (Store old = legacy(backup, new BettingSchema(List.of()))) {   // the copy as it was: schema 1, its data, no games
            assertThat(version(old)).isEqualTo(1);
            assertThat(Db.first(old, "SELECT value FROM settings WHERE name = 'theme'", rs -> rs.getString(1))).contains("black");
            assertThat(Db.query(old, "SELECT name FROM sqlite_master WHERE name = 'games'", rs -> rs.getString(1))).isEmpty();
        }
    }

    @Test
    void aDatabaseFromBeforeSchemaVersionsIsBackedUpToo() throws Exception {
        Path db = tmp.resolve("data/test.db");
        try (Store s = legacy(db, new BettingSchema(List.of()))) {
            Db.update(s, "INSERT INTO settings (name, value) VALUES ('theme', 'black')");
            Db.update(s, "PRAGMA user_version = 0");   // as every database made before versions were recorded
        }
        try (Store s = legacy(db, new BettingSchema(List.of(sql("CREATE TABLE games (id INTEGER)"))))) {
            assertThat(version(s)).isEqualTo(2);
        }
        assertThat(tmp.resolve("data/test.before-schema-2.db")).exists();
    }

    @Test
    void aFailedMigrationChangesNothingAndSaysWhy() {
        Path db = tmp.resolve("data/test.db");
        legacy(db, new BettingSchema(List.of())).close();
        var steps = List.of(sql("CREATE TABLE games (id INTEGER); INSERT INTO nowhere VALUES (1)"));
        assertThatThrownBy(() -> legacy(db, new BettingSchema(steps))).hasMessageContaining("schema 2");
        try (Store s = legacy(db, new BettingSchema(List.of()))) {
            assertThat(version(s)).isEqualTo(1);
            assertThat(Db.query(s, "SELECT name FROM sqlite_master WHERE name = 'games'", rs -> rs.getString(1))).isEmpty();
        }
    }

    @Test
    void schema2MovesMatchesIntoGamesKeepingTheirIdsAndRemembersGoalApisNumbers() {
        Path db = tmp.resolve("data/test.db");
        try (Store s = legacy(db, new BettingSchema(List.of()))) {   // schema 1
            Db.update(s, "INSERT INTO matches (id, competition, utc_date, status, home_team_id, away_team_id, home_goals, away_goals) "
                    + "VALUES (812812, 'PL', '2026-12-27T19:00:00Z', 'FINISHED', 3429, 141, 2, 1), "
                    + "(7, 'PL', NULL, 'SCHEDULED', 1, 2, NULL, NULL)");   // no kick-off: not a game
            Db.update(s, "INSERT INTO live_follow (tournament, kickoff, home, away) VALUES ('epl', 'k', 'A', 'B')");
        }
        try (Store s = new Store(db, new BettingSchema())) {
            assertThat(version(s)).isEqualTo(BettingSchema.currentVersion());
            assertThat(Db.query(s, "SELECT id || ' ' || kickoff_at || ' ' || home_goals FROM games", rs -> rs.getString(1)))
                    .containsExactly("812812 2026-12-27T19:00:00Z 2");
            assertThat(Db.query(s, "SELECT source || ' ' || source_id || ' ' || game_id FROM game_sources", rs -> rs.getString(1)))
                    .containsExactly("goal-number 812812 812812");
            assertThat(Db.query(s, "SELECT name FROM sqlite_master WHERE name = 'matches'", rs -> rs.getString(1))).isEmpty();
            assertThat(Db.query(s, "SELECT name FROM pragma_table_info('live_follow')", rs -> rs.getString(1))).containsExactly("game_id");
        }
        assertThat(tmp.resolve("data/test.before-schema-2.db")).exists();
    }

    @Test
    void aDatabaseFromANewerVersionOfTheAppIsLeftAlone() {
        Path db = tmp.resolve("data/test.db");
        try (Store s = new Store(db, new BettingSchema())) {
            Db.update(s, "PRAGMA user_version = 99");
        }
        assertThatThrownBy(() -> new Store(db, new BettingSchema())).hasMessageContaining("newer version");
    }

    @Test
    void anOlderDatabaseLosesItsUnusedKeyValueTable() {
        Path db = tmp.resolve("data/test.db");
        try (Store s = legacy(db, new BettingSchema(List.of()))) {   // a database from before schema versions
            Db.update(s, "CREATE TABLE saved (key TEXT PRIMARY KEY, value TEXT, saved_at INTEGER)");
            s.markRefreshed("old-files-imported", Instant.now());
            Db.update(s, "PRAGMA user_version = 0");
        }
        try (Store s = open()) {
            assertThat(Db.query(s, "SELECT name FROM sqlite_master WHERE name = 'saved'", rs -> rs.getString(1))).isEmpty();
            assertThat(s.refreshedAt("old-files-imported")).isEmpty();
        }
    }

    @Test
    void unusedSpaceIsGivenBackWhenMostOfTheFileIsEmpty() {
        try (Store s = open()) {
            String big = "x".repeat(100_000);
            for (int i = 0; i < 20; i++) {
                Db.update(s, "INSERT INTO teams (id, name) VALUES (?, ?)", i, big);
            }
            Db.update(s, "DELETE FROM teams");
            long before = Db.first(s, "PRAGMA freelist_count", rs -> rs.getLong(1)).orElseThrow();
            s.compact();
            assertThat(before).isGreaterThan(0);
            assertThat(Db.first(s, "PRAGMA freelist_count", rs -> rs.getLong(1)).orElseThrow()).isZero();
            s.compact();   // nothing to do the second time
        }
    }

    @Test
    void aClosedDatabaseSaysWhatWentWrong() {
        Store s = open();
        s.close();
        assertThatThrownBy(() -> s.refreshedAt("x")).isInstanceOf(IllegalStateException.class).hasMessageContaining("Database error");
        assertThatThrownBy(() -> Db.update(s, "DELETE FROM teams")).isInstanceOf(DataAccessException.class);
    }

    @Test
    void clearDataEmptiesEverythingButTheKeysSettingsAndFavouritesAtOnceWithABackupFirst() throws Exception {
        Path db = tmp.resolve("data/clear.db");
        try (Store s = new Store(db, new BettingSchema())) {
            Db.update(s, "INSERT INTO settings (name, value) VALUES ('key/goal-api', 'k1')");
            Db.update(s, "INSERT INTO teams (id, name) VALUES (57, 'Arsenal FC')");
            Db.update(s, "INSERT INTO teams (id, name) VALUES (61, 'Chelsea FC')");
            Db.update(s, "INSERT INTO games (id, competition, kickoff_at, home_team_id, away_team_id) VALUES (1, 'PL', '2030-01-01T15:00:00Z', 57, 61)");
            Db.update(s, "INSERT INTO favourites (position, team_id) VALUES (1, 57)");

            s.clearData();

            assertThat(Db.first(s, "SELECT value FROM settings WHERE name = 'key/goal-api'", rs -> rs.getString(1))).contains("k1");
            assertThat(Db.first(s, "SELECT COUNT(*) FROM games", rs -> rs.getInt(1)).orElse(-1)).isZero();
            assertThat(Db.first(s, "SELECT COUNT(*) FROM teams", rs -> rs.getInt(1)).orElse(-1)).isZero();
            assertThat(Db.first(s, "SELECT name FROM favourites WHERE team_id IS NULL", rs -> rs.getString(1))).contains("Arsenal FC");
            try (var files = Files.list(db.getParent())) {   // no backup copy any more
                assertThat(files.map(p -> p.getFileName().toString())).noneMatch(n -> n.contains("before-clear"));
            }
        }
    }
}
