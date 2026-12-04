package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * One way to run SQL, in one place (code-health spec): SQL runs only in repository/, through JdbcClient (db.sql), and
 * nothing uses the template's old Store.update / query / first helpers, which are going away.
 */
class SqlPlacementTest {

    static final Pattern OLD_HELPERS = Pattern.compile("\\bstore\\.(update|query|first)\\(");
    static final Pattern SQL_CALL = Pattern.compile("\\.sql\\(");

    @Test
    void sqlRunsOnlyInRepositoriesThroughJdbcClient() throws IOException {
        List<String> oldHelpers = new ArrayList<>();
        List<String> outside = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                boolean repository = p.getParent().getFileName().toString().equals("repository");
                List<String> lines = Files.readAllLines(p);
                for (int i = 0; i < lines.size(); i++) {
                    String line = lines.get(i).trim();
                    if (line.startsWith("*") || line.startsWith("//") || line.startsWith("/*")) {
                        continue;   // comments may mention them
                    }
                    String where = p.getFileName() + ":" + (i + 1);
                    if (OLD_HELPERS.matcher(line).find()) {
                        oldHelpers.add(where);
                    }
                    if (!repository && SQL_CALL.matcher(line).find()) {
                        outside.add(where);
                    }
                }
            }
        }
        assertThat(oldHelpers).as("use db.sql(...) (JdbcClient) instead of store.update / query / first").isEmpty();
        assertThat(outside).as("move this SQL into a repository").isEmpty();
    }
}
