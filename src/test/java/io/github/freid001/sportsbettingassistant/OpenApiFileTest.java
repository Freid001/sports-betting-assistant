package io.github.freid001.sportsbettingassistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;
import java.util.prefs.Preferences;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import io.github.clockworkcastle.quartermaster.LocalApp;

/**
 * docs/openapi.yaml is the app's API as it is: the app is started (a temporary database, no keys, so no calls out),
 * its OpenAPI description read, and compared with the saved file. A different API rewrites the file and fails, so
 * the change is seen and committed with the code. Missing, it's written.
 */
@SpringBootTest(classes = SportsBettingAssistantApplication.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class OpenApiFileTest {

    static final Path FILE = Path.of("docs/openapi.yaml");
    static final String SERVER = "http://sportsbetting.localhost:8517";   // the address the app opens at
    static final String ID = "openapi" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) throws Exception {
        String file = Files.createTempDirectory("openapi").resolve("test.db").toString();
        r.add("local-app.publisher", () -> "local-app-tests");
        r.add("local-app.id", () -> ID);
        r.add("local-app.debug.tools", () -> "true");
        r.add("store.file", () -> file);
        r.add("springdoc.writer-with-order-by-keys", () -> "true");   // the same order every time
        LocalApp.springDefaults(Map.of()).forEach((key, value) -> {
            if (key.startsWith("springdoc.")) {
                r.add(key, () -> value);
            }
        });
    }

    @AfterAll
    static void forget() throws Exception {
        Preferences.userRoot().node("local-app-tests/" + ID).removeNode();
    }

    @LocalServerPort
    int port;

    @Test
    void theSavedApiDescriptionIsTheAppsApi() throws Exception {
        HttpResponse<String> res = HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/v3/api-docs.yaml")).build(),
                HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
        assertThat(res.statusCode()).isEqualTo(200);
        String now = res.body().replace("http://localhost:" + port, SERVER).replace("\r\n", "\n");
        assertThat(now).contains("/api/football/games/{sport}").doesNotContainIgnoringCase("apiKey=");
        if (!Files.exists(FILE)) {
            Files.writeString(FILE, now, StandardCharsets.UTF_8);
            return;
        }
        String saved = Files.readString(FILE, StandardCharsets.UTF_8).replace("\r\n", "\n");
        if (!saved.equals(now)) {
            Files.writeString(FILE, now, StandardCharsets.UTF_8);
        }
        assertThat(saved).as("The API changed: docs/openapi.yaml was rewritten, commit it with the change").isEqualTo(now);
    }
}
