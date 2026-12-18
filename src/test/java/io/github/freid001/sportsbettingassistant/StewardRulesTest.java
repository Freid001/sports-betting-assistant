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
 * code-health "Steward rules hold no code as text": Steward's annotations name classes and hold numbers, never an
 * expression ("@bean.method()", "#argument"), and every action is a class, never Action.of(...).
 */
class StewardRulesTest {

    /** A Steward rule annotation with a quoted @ or # in it: code written as text. */
    static final Pattern EXPRESSION = Pattern.compile("@(ForEach|With|Pages|SaveWith|Cost|CountFrom)\\b[^\\n]*\"[^\"\\n]*[@#][^\"\\n]*\"");

    static List<String> offences(String source) {
        List<String> out = new ArrayList<>();
        if (EXPRESSION.matcher(source).find()) {
            out.add("an expression in a Steward annotation");
        }
        if (source.contains("Action.of(")) {
            out.add("Action.of(...): make it a class implementing StewardAction");
        }
        return out;
    }

    @Test
    void noneInTheApp() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                offences(Files.readString(p)).forEach(o -> found.add(p.getFileName() + ": " + o));
            }
        }
        assertThat(found).isEmpty();
    }

    @Test
    void itWouldCatchThem() {
        assertThat(offences("    @SaveWith(\"@goalStats.saveTeams(#league, #response)\")\n")).hasSize(1);
        assertThat(offences("    @ForEach(param = \"league\", values = \"@refreshLists.competitions()\")\n")).hasSize(1);
        assertThat(offences("Action LINEUPS = Action.of(\"goal-api\", \"lineups\", Cost.each(1));")).hasSize(1);
        assertThat(offences("    @ForEach(value = RefreshLists.Mine.class, after = \"fixtures\")\n    @Cost(1)\n")).isEmpty();
    }
}
