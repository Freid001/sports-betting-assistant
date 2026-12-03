package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Keeps the OpenSpec specs honest: every test a requirement names on its "Checked by:" line must exist under
 * src/test (a Java test class or a JavaScript test file). Tests of another project (the template's) are skipped.
 */
class SpecChecksTest {

    private static final Pattern NAME = Pattern.compile("(the template's\\s+)?`([^`]+)`");

    @Test
    void everyTestNamedInTheSpecsExists() throws IOException {
        Set<String> testFiles;
        try (Stream<Path> files = Files.walk(Path.of("src/test"))) {
            testFiles = files.filter(Files::isRegularFile).map(p -> p.getFileName().toString()).collect(Collectors.toSet());
        }
        List<Path> specs;
        try (Stream<Path> files = Files.walk(Path.of("openspec/specs"))) {
            specs = files.filter(p -> p.getFileName().toString().equals("spec.md")).toList();
        }
        List<String> missing = new ArrayList<>();
        int named = 0;
        for (Path spec : specs) {
            for (String line : Files.readAllLines(spec)) {
                if (!line.startsWith("Checked by:")) {
                    continue;
                }
                Matcher m = NAME.matcher(line);
                while (m.find()) {
                    if (m.group(1) != null) {
                        continue;
                    }
                    String name = m.group(2);
                    named++;
                    if (!testFiles.contains(name.contains(".") ? name : name + ".java")) {
                        missing.add(spec.getParent().getFileName() + ": " + name);
                    }
                }
            }
        }
        assertThat(named).as("tests named on Checked by: lines (is the parser still reading them?)").isGreaterThan(10);
        assertThat(missing).as("tests named in openspec/specs that don't exist").isEmpty();
    }
}
