package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.web.client.RestClient;

import io.github.clockworkcastle.steward.Steward;
import io.github.clockworkcastle.steward.StewardGuard;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.freid001.sportsbettingassistant.config.GoalApiProperties;
import io.github.freid001.sportsbettingassistant.service.SettingsService;

/**
 * GOAL API (https://api.goal-api.com/v1), free plan 1,000 calls a day. Read-only. The key comes from
 * the key saved on the Settings page, is sent as a Bearer token and is never shown to the browser.
 * Also keeps the calls-left numbers from the last response, for the Live Stats pop-up.
 * test(): one call as asked (GoalApiDebugController: Settings › Debugging's "Try a GOAL API call").
 */
@Component
public class GoalApiClient {

    /** Only simple read paths like /fixtures/live or /fixtures/123/statistics (no "." or ".." segments). */
    private static final Pattern SAFE_PATH =
            Pattern.compile("^/[A-Za-z0-9_\\-]+(/(?!\\.{1,2}(?:/|$))[A-Za-z0-9_\\-:.]+){0,4}$");
    private static final String[] RATE_HEADERS = {"X-RateLimit-Limit", "X-RateLimit-Remaining", "X-RateLimit-Reset", "X-RateLimit-Type"};

    private final RestClient http;
    private final String apiKey;          // tests only: the app uses the Settings page's key
    private SettingsService settings;   // the Settings page's key, if saved
    private volatile Map<String, Object> usage = new LinkedHashMap<>();   // without Steward (tests): the last headers
    private final Steward steward;

    /** The app's: Spring's RestClient.Builder (its HTTP settings and observation), the address from application.yaml. */
    @Autowired
    public GoalApiClient(RestClient.Builder builder, GoalApiProperties props, ObjectProvider<Steward> steward) {
        this("", builder, props.baseUrl(), steward.getIfAvailable());
    }

    /** Tests: a key of their own and a stand-in server (no Steward: the headers are kept here). */
    public GoalApiClient(String apiKey, String baseUrl) {
        this(apiKey, RestClient.builder(), baseUrl, null);
    }

    /** Tests: guarded by this Steward. */
    public GoalApiClient(String apiKey, String baseUrl, Steward steward) {
        this(apiKey, RestClient.builder(), baseUrl, steward);
    }

    private GoalApiClient(String apiKey, RestClient.Builder builder, String baseUrl, Steward steward) {
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.steward = steward;
        builder.baseUrl(baseUrl)   // Spring observes each call: in the trace under this name (DevTools Server-Timing, log)
                .observationConvention(ApiCalls.named("GOAL API"));
        if (steward != null) {     // every call checked before it's sent, every answer read (GoalApiAllowance.NAME)
            builder.requestInterceptor(new StewardGuard(steward, GoalApiAllowance.NAME, 1));
        }
        this.http = builder.build();
    }

    @Autowired(required = false)
    public void setSettings(SettingsService settings) {
        this.settings = settings;
    }

    /** The key in use now, from the Settings page (read on every call, so a new key works without a restart). */
    private String key() {
        return settings != null ? settings.apiKey("goal-api") : apiKey;
    }

    public boolean configured() {
        return !key().isEmpty();
    }

    /** Calls left today etc.: limit, remaining, reset (seconds since 1970), checkedAt. From Steward when there is one. */
    public Map<String, Object> usage() {
        if (steward == null) {
            return usage;
        }
        Steward.Now n = steward.now(GoalApiAllowance.NAME);
        Map<String, Object> u = new LinkedHashMap<>();
        u.put("limit", String.valueOf(n.limit()));
        u.put("remaining", String.valueOf(n.left()));
        u.put("reset", n.resetsAt() == null ? null : String.valueOf(n.resetsAt().getEpochSecond()));
        u.put("checkedAt", n.checkedAt() == null ? null : n.checkedAt().toString());
        return u;
    }

    /** Lets the service restore saved usage after a restart. */
    public void restoreUsage(Map<String, Object> saved) {
        if (saved != null && usage.isEmpty()) {
            usage = new LinkedHashMap<>(saved);
        }
    }

    /** Remaining calls today (Steward's count, the API's when it said), or -1 if not known yet. */
    public long remaining() {
        if (steward != null) {
            return steward.now(GoalApiAllowance.NAME).left();
        }
        Object r = usage.get("remaining");
        try {
            return r == null ? -1 : Long.parseLong(String.valueOf(r));
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** One GET, parsed. Throws with GOAL API's message if it fails. */
    public Map<String, Object> getJson(String path, Map<String, String> params) {
        Raw raw = fetch(path, params);
        if (raw.status / 100 != 2) {
            String msg = raw.body.length() > 200 ? raw.body.substring(0, 200) : raw.body;
            throw new IllegalStateException("GOAL API " + raw.status + ": " + msg);
        }
        return JsonMaps.parseOrThrow(raw.body);
    }

    private record Raw(int status, String body, HttpHeaders rate) {
    }

    private Raw fetch(String path, Map<String, String> params) {
        if (!SAFE_PATH.matcher(path).matches()) {
            throw new IllegalArgumentException("bad path");
        }
        if (!configured()) {
            throw new IllegalStateException("No GOAL API key: add it on the Settings page.");
        }
        return http.get()
                .uri(b -> {
                    b.path(path);
                    params.forEach(b::queryParam);
                    return b.build();
                })
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + key())
                .exchange((req, res) -> {
                    HttpHeaders h = new HttpHeaders();
                    for (String n : RATE_HEADERS) {
                        String v = res.getHeaders().getFirst(n);
                        if (v != null) {
                            h.set(n, v);
                        }
                    }
                    if (h.getFirst("X-RateLimit-Remaining") != null) {
                        Map<String, Object> u = new LinkedHashMap<>();
                        u.put("limit", h.getFirst("X-RateLimit-Limit"));
                        u.put("remaining", h.getFirst("X-RateLimit-Remaining"));
                        u.put("reset", h.getFirst("X-RateLimit-Reset"));
                        u.put("checkedAt", Instant.now().toString());
                        usage = u;
                    }
                    return new Raw(res.getStatusCode().value(),
                            new String(res.getBody().readAllBytes(), StandardCharsets.UTF_8), h);
                });
    }

    /** A debug call's answer: GOAL API's status, its body as sent, and its calls-left headers. */
    public record Tried(int status, String body, Map<String, String> rateLimit) {
    }

    /**
     * One GET to GOAL API as asked (a debug tool): its status, JSON and calls-left headers. A bad path is an
     * IllegalArgumentException (400); no key or no answer an IllegalStateException (503).
     */
    public Tried test(String path, Map<String, String> all) {
        all.remove("path");
        Raw raw;
        try {
            raw = fetch(path, all);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (RuntimeException e) {
            throw new IllegalStateException(e.getMessage(), e);
        }
        Map<String, String> rate = new LinkedHashMap<>();
        for (String n : RATE_HEADERS) {
            String v = raw.rate.getFirst(n);
            if (v != null) {
                rate.put(n, v);
            }
        }
        return new Tried(raw.status, raw.body, rate);
    }
}
