package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Classes stay small (code-health spec): no main Java class over 600 lines. The big ones still to be split are listed
 * with their size today, and may only shrink: a listed class that grows fails, and one that's now small enough must
 * be taken off the list. Adding a class to the list needs a decision entry.
 */
class ClassSizeTest {

    static final int MAX_LINES = 600;

    /** Still to be split, with the most lines each may have (their size when listed; lower it as they shrink). */
    static final Map<String, Integer> STILL_TO_SPLIT = Map.of(
            "LiveService.java", 1049,         // split-live-service: being split, one job per step
            "FootballRepository.java", 779,
            "OddsCacheService.java", 730,
            "GoalStats.java", 655);

    @Test
    void noClassIsOver600Lines() throws IOException {
        List<String> tooBig = new ArrayList<>();
        List<String> shrunk = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                long lines;
                try (Stream<String> l = Files.lines(p)) {
                    lines = l.count();
                }
                String name = p.getFileName().toString();
                int allowed = STILL_TO_SPLIT.getOrDefault(name, MAX_LINES);
                if (lines > allowed) {
                    tooBig.add(name + ": " + lines + " lines (at most " + allowed + ")");
                }
                if (STILL_TO_SPLIT.containsKey(name) && lines <= MAX_LINES) {
                    shrunk.add(name + ": " + lines + " lines, take it off STILL_TO_SPLIT");
                }
            }
        }
        assertThat(tooBig).as("split these (or, for a listed one, don't let it grow)").isEmpty();
        assertThat(shrunk).as("small enough now").isEmpty();
    }
}
