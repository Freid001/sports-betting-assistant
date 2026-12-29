package io.github.freid001.sportsbettingassistant.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;

/** code-health "Logs hold names only": a failure is logged by its API and status, or its type; never its message. */
class FailuresTest {

    @Test
    void aRefusalIsItsApiAndStatusWithoutTheBody() {
        ApiRefused goal = new ApiRefused("GOAL API", 401, "{\"error\":\"key abc123 is invalid\"}");
        assertThat(goal.getMessage()).isEqualTo("GOAL API 401: {\"error\":\"key abc123 is invalid\"}");   // shown on the page
        assertThat(Failures.forLog(goal)).isEqualTo("GOAL API 401");
        assertThat(Failures.forLog(new OddsRefused(429, "Usage quota has been reached"))).isEqualTo("The Odds API 429");
    }

    @Test
    void anythingElseIsItsTypeNotItsSql() {
        var db = new DataIntegrityViolationException("PreparedStatementCallback; SQL [INSERT INTO games VALUES (?)]");
        assertThat(Failures.forLog(db)).isEqualTo("DataIntegrityViolationException").doesNotContain("SQL");
    }

    /** No log line in the app writes an exception's message (it can hold a response body or SQL). */
    @Test
    void noLogLineWritesAnExceptionsMessage() throws IOException {
        Pattern logged = Pattern.compile("log\\.(trace|debug|info|warn|error)\\([^;]*getMessage\\(\\)");
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (logged.matcher(Files.readString(p)).find()) {
                    found.add(p.getFileName().toString());
                }
            }
        }
        assertThat(found).as("use Failures.forLog(e)").isEmpty();
    }
}
