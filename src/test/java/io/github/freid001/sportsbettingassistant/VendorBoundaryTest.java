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
 * The Odds API's field names stay in its adapter (vendor/theoddsapi): the rest of the app and the page scripts use
 * our records' names (kickoffAt, homeName, prices...). Decision B9/D14; the change own-data-model-odds.
 */
class VendorBoundaryTest {

    /** The Odds API's own JSON names (as a quoted Java string, or a page script's property). */
    static final List<String> ODDS_API_NAMES = List.of("commence_time", "home_team", "away_team", "sport_key", "sport_title",
            "outcomes", "last_update", "extras_fetched_at", "x-requests-remaining", "x-requests-last", "x-requests-used");

    static final Path JAVA = Path.of("src/main/java/io/github/freid001/sportsbettingassistant");
    static final Path JS = Path.of("src/main/resources/static/js");

    @Test
    void theOddsApisNamesAreOnlyInItsAdapter() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path f : files(JAVA, ".java")) {
            if (f.startsWith(JAVA.resolve("vendor/theoddsapi"))) {
                continue;
            }
            String code = Files.readString(f);
            for (String name : ODDS_API_NAMES) {
                if (code.contains("\"" + name + "\"")) {
                    found.add(JAVA.relativize(f) + ": \"" + name + "\"");
                }
            }
        }
        for (Path f : files(JS, ".js")) {
            String code = Files.readString(f);
            for (String name : ODDS_API_NAMES) {
                if (Pattern.compile("(\\.|\\b)" + Pattern.quote(name) + "\\b(?!_)").matcher(code.replaceAll("//[^\\n]*", "")).find()) {
                    found.add(JS.relativize(f) + ": " + name);
                }
            }
        }
        assertThat(found).as("The Odds API's names outside vendor/theoddsapi").isEmpty();
    }

    @Test
    void onlyTheAdapterTalksToTheOddsApisClient() throws IOException {
        List<String> found = new ArrayList<>();
        for (Path f : files(JAVA, ".java")) {
            if (f.startsWith(JAVA.resolve("vendor/theoddsapi"))) {
                continue;
            }
            if (Files.readString(f).contains("OddsApiClient")) {
                found.add(JAVA.relativize(f).toString());
            }
        }
        assertThat(found).as("uses The Odds API's client directly (go through OddsProvider)").isEmpty();
    }

    private static List<Path> files(Path root, String ending) throws IOException {
        try (Stream<Path> s = Files.walk(root)) {
            return s.filter(p -> p.toString().endsWith(ending)).toList();
        }
    }
}
