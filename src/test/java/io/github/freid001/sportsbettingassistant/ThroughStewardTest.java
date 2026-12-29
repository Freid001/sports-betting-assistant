package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import io.github.clockworkcastle.steward.endpoint.SaveWith;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsEndpoints;

/**
 * code-health "Every API call goes through Steward's endpoints": only the endpoints' own classes (GoalCalls, OddsCalls)
 * send a request to GOAL API or The Odds API, so Steward plans, counts, saves and logs each. The exceptions are named:
 * the clients themselves, Settings' Test Key, the GOAL API debug tool (absent when deployed) and The Odds API's free
 * balance check. Nothing calls the endpoints' classes' own helpers around Steward's proxy either.
 */
class ThroughStewardTest {

    static final Path JAVA = Path.of("src/main/java/io/github/freid001/sportsbettingassistant");

    /** Sends a request: GOAL API's getJson / debug test, or a GET of a path on either client. */
    static final Pattern REQUEST = Pattern.compile("\\bgetJson\\(|\\.test\\(path|\\b\\w+\\.get\\(\"/|\\bclient\\.get\\(");

    /** An endpoints class's helper called directly: around Steward's proxy. */
    static final Pattern AROUND = Pattern.compile("\\b(GoalCalls|OddsCalls)\\.\\w+\\(");

    /** Allowed to send requests, and why. */
    static final Map<String, String> ALLOWED = Map.of(
            "vendor/goalapi/GoalCalls.java", "GOAL API's endpoints",
            "vendor/goalapi/GoalApiClient.java", "the client itself",
            "vendor/theoddsapi/OddsCalls.java", "The Odds API's endpoints",
            "vendor/theoddsapi/OddsApiClient.java", "the client itself",
            "vendor/theoddsapi/OddsApiAllowance.java", "Steward's free balance check (/sports)",
            "config/BettingApis.java", "Settings' Test Key",
            "controller/GoalApiDebugController.java", "the debug tool (absent when deployed)");

    static List<String> offences(String file, String source) {
        String code = source.replaceAll("(?m)^\\s*(//|\\*|/\\*\\*).*$", "");   // comments and javadoc aside
        List<String> out = new ArrayList<>();
        if (!ALLOWED.containsKey(file) && REQUEST.matcher(code).find()) {
            out.add(file + ": sends an API request itself");
        }
        String own = file.replaceAll(".*/", "").replace(".java", "");
        var around = AROUND.matcher(code);
        while (around.find()) {
            if (!around.group(1).equals(own)) {
                out.add(file + ": calls " + around.group() + "...) around Steward's proxy");
            }
        }
        return out;
    }

    @Test
    void everyApiCallGoesThroughStewardsEndpoints() throws IOException {
        List<String> found = new ArrayList<>();
        try (Stream<Path> files = Files.walk(JAVA)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                found.addAll(offences(JAVA.relativize(p).toString().replace('\\', '/'), Files.readString(p)));
            }
        }
        assertThat(found).isEmpty();
    }

    /** The two shortcuts found on 23 Dec 2026, and others like them, fail the check. */
    @Test
    void itWouldCatchTheShortcuts() {
        assertThat(offences("vendor/goalapi/GoalStats.java", "    saveTeams(code, GoalCalls.teams(api, code));")).hasSize(1);
        assertThat(offences("vendor/goalapi/GoalPlayers.java", "    found = data(calls.get(\"/players/search\", Map.of(\"q\", q)));")).hasSize(1);
        assertThat(offences("vendor/goalapi/GoalStats.java", "    return api.getJson(path, params);")).hasSize(1);
        assertThat(offences("service/OddsRefresh.java", "    ResponseEntity<String> r = client.get(path, params);")).hasSize(1);
        assertThat(offences("vendor/goalapi/GoalCalls.java", "    return api.getJson(\"/leagues\", Map.of());")).isEmpty();
        assertThat(offences("service/Live.java", "    // GoalCalls.teams(api, code) used to be called here")).isEmpty();
    }

    /**
     * One way to save: every endpoint that brings back data names its saver (@SaveWith), so Steward saves it with the
     * fetch; none saves inside its call (StewardEndpoints.save). Not kept: the sports in season (read each refresh)
     * and which markets a bookmaker has (a developer's test call, "for building the app": no page asks for it).
     */
    @Test
    void everyEndpointSavesThroughItsSaver() throws IOException {
        List<String> missing = new ArrayList<>();
        for (Class<?> api : List.of(GoalEndpoints.class, OddsEndpoints.class)) {
            for (var m : api.getDeclaredMethods()) {
                if (!m.isDefault() && !Modifier.isStatic(m.getModifiers()) && !List.of("sports", "markets").contains(m.getName())
                        && !m.isAnnotationPresent(SaveWith.class)) {
                    missing.add(api.getSimpleName() + "." + m.getName());
                }
            }
        }
        assertThat(missing).as("endpoints without @SaveWith").isEmpty();
        List<String> inside = new ArrayList<>();
        try (Stream<Path> files = Files.walk(JAVA)) {
            for (Path p : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (Files.readString(p).contains("StewardEndpoints.save(")) {
                    inside.add(p.getFileName().toString());
                }
            }
        }
        assertThat(inside).as("saving inside a call").isEmpty();
    }
}
