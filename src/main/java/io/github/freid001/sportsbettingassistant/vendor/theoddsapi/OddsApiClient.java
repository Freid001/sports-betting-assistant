package io.github.freid001.sportsbettingassistant.vendor.theoddsapi;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;

import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.steward.AllowanceInterceptor;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.config.OddsApiProperties;
import io.github.freid001.sportsbettingassistant.service.SettingsService;

/**
 * Read-only client for The Odds API (https://the-odds-api.com/liveapi/guides/v4/).
 * The API key is the one saved on the Settings page; it is never sent to the browser. The app uses it through
 * {@link TheOddsApiOdds}, which turns its answers into our records.
 */
@Component
public class OddsApiClient {

    /** Quota headers returned by The Odds API, passed through to the browser. */
    public static final List<String> QUOTA_HEADERS =
            List.of("x-requests-remaining", "x-requests-used", "x-requests-last");

    private final RestClient http;
    private final String apiKey;          // tests only: the app uses the Settings page's key
    private SettingsService settings;   // the Settings page's key, if saved

    /** The app's: Spring's RestClient.Builder (its HTTP settings and observation), the address from application.yaml. */
    @Autowired
    public OddsApiClient(RestClient.Builder builder, OddsApiProperties props, ObjectProvider<Steward> steward) {
        this("", builder, props.baseUrl(), steward.getIfAvailable());
    }

    /** Tests: a key of their own and a stand-in server (no Steward). */
    public OddsApiClient(String apiKey, String baseUrl) {
        this(apiKey, RestClient.builder(), baseUrl, null);
    }

    /** Tests: guarded by this Steward. */
    public OddsApiClient(String apiKey, String baseUrl, Steward steward) {
        this(apiKey, RestClient.builder(), baseUrl, steward);
    }

    private OddsApiClient(String apiKey, RestClient.Builder builder, String baseUrl, Steward steward) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        builder.baseUrl(baseUrl)   // Spring observes each call: in the trace under this name (DevTools Server-Timing, log)
                .observationConvention(ApiCalls.named("The Odds API"));
        if (steward != null) {     // every call checked before it's sent, every answer read (OddsApiAllowance.NAME)
            builder.requestInterceptor(new AllowanceInterceptor(steward, OddsApiAllowance.NAME, 1));
        }
        this.http = builder.build();
    }

    @Autowired(required = false)
    public void setSettings(SettingsService settings) {
        this.settings = settings;
    }

    /** The key in use now, from the Settings page (read on every call, so a new key works without a restart). */
    private String key() {
        return settings != null ? settings.apiKey("odds-api") : apiKey;
    }

    public boolean hasKey() {
        return !key().isEmpty();
    }

    /** GET a path on The Odds API and return its JSON body, status and quota headers. */
    public ResponseEntity<String> get(String path, Map<String, String> params) {
        if (!hasKey()) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).contentType(MediaType.APPLICATION_PROBLEM_JSON)
                    .body(JsonMaps.write(problem(HttpStatus.SERVICE_UNAVAILABLE, "No Odds API key: add it on the Settings page.")));
        }
        String apiKey = key();
        return http.get()
                .uri(builder -> {
                    builder.path(path);
                    params.forEach((name, value) -> {
                        if (value != null && !value.isBlank()) {
                            builder.queryParam(name, value.trim());
                        }
                    });
                    return builder.build();
                })
                .header("x-api-key", apiKey)      // a header, never the address: addresses end up in logs
                .exchange((request, response) -> {
                    HttpHeaders out = new HttpHeaders();
                    out.setContentType(MediaType.APPLICATION_JSON);
                    for (String name : QUOTA_HEADERS) {
                        String value = response.getHeaders().getFirst(name);
                        if (value != null) {
                            out.set(name, value);
                        }
                    }
                    String body = readBody(response.getBody());
                    return ResponseEntity.status(response.getStatusCode()).headers(out).body(body);
                });
    }

    private static String readBody(InputStream in) throws IOException {
        return in == null ? "" : new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }

    /** A Problem Details body: title, status, detail. */
    private static Map<String, Object> problem(HttpStatus status, String detail) {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("title", status.getReasonPhrase());
        p.put("status", status.value());
        p.put("detail", detail);
        return p;
    }
}
