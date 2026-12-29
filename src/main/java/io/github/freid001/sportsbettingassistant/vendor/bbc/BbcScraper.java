package io.github.freid001.sportsbettingassistant.vendor.bbc;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.quartermaster.debug.ApiCalls;
import io.github.freid001.sportsbettingassistant.model.live.LiveAnswers;

/**
 * A scraper, not an API: it reads BBC Sport's public web pages, so it can break whenever the BBC changes them (then
 * nothing is found and no button shows). Read gently: only while a game is live, a few requests at most.
 * <p>
 * Whether BBC has a game on the radio or TV, for a "Listen on BBC Radio 5 Live" / "Watch on BBC One" button on the match
 * page. Only while the game is live and being watched: BBC Sport's fixtures page for the day gives the game's own live
 * page (found by the two team names), and that page names the station of its media player ("BBC Radio 5 Live"). Checked
 * at most 4 times a game, 5 minutes apart (BBC sometimes adds commentary after kick-off); a station found is kept. No API
 * calls: 2 requests to bbc.co.uk the first time, 1 for each re-check. If BBC changes its pages, nothing is found and no
 * button shows; nothing else depends on it.
 */
@Component
public class BbcScraper {

    private static final Logger log = LoggerFactory.getLogger(BbcScraper.class);
    private static final ZoneId UK = ZoneId.of("Europe/London");
    static final String SITE = "https://www.bbc.co.uk";
    static final Duration RECHECK = Duration.ofMinutes(5);
    static final int CHECKS = 4;

    /** What's known about one game: its BBC live page, the station (null: none found yet), checks made, the last one. */
    record Seen(String page, String station, int checks, Instant at) {
    }

    private final Function<String, String> fetch;   // url -> the page's HTML, or null
    private final Map<String, Seen> seen = new ConcurrentHashMap<>();
    /** The time now (tests move it on). */
    Supplier<Instant> clock = Instant::now;

    public BbcScraper() {
        this(BbcScraper::get);
    }

    BbcScraper(Function<String, String> fetch) {
        this.fetch = fetch;
    }

    /**
     * The game's BBC coverage: {url, station, kind ("radio" / "tv")} once found; {checks, checkedAt, done} when checked
     * and nothing found (yet); {} before any check. Checks BBC only while
     * the game is live (and not more than every 5 minutes, at most 4 times); else answers from what it has.
     */
    public synchronized LiveAnswers.BbcCoverage coverage(String id, String home, String away, String kickoff, boolean live) {
        Seen s = seen.get(id);
        boolean finished = s != null && (s.station() != null || s.checks() >= CHECKS);
        boolean due = live && !finished && home != null && away != null && kickoff != null
                && (s == null || !clock.get().isBefore(s.at().plus(RECHECK)));
        if (due) {
            s = check(home, away, kickoff, s);
            seen.put(id, s);
        }
        if (s != null && s.station() != null) {
            return new LiveAnswers.BbcCoverage(SITE + s.page(), s.station(), kind(s.station()), null, null, null);
        }
        if (s != null) {   // checked, nothing (yet): how many times, when, and whether it's given up
            return new LiveAnswers.BbcCoverage(null, null, null, s.checks(), s.at().toString(), s.checks() >= CHECKS);
        }
        return LiveAnswers.BbcCoverage.NONE;
    }

    private Seen check(String home, String away, String kickoff, Seen before) {
        String page = before == null ? null : before.page();
        String station = null;
        try {
            if (page == null) {
                String date = LocalDate.ofInstant(Instant.parse(kickoff), UK).toString();
                page = liveLink(fetch.apply(SITE + "/sport/football/scores-fixtures/" + date), home, away);
            }
            station = page == null ? null : station(fetch.apply(SITE + page));
        } catch (RuntimeException e) {
            log.info("BBC coverage for {} v {}: {}", home, away, Failures.forLog(e));
        }
        log.info("BBC coverage for {} v {}: {}", home, away,
                page == null ? "game not found on BBC's fixtures page" : station == null ? "no radio or TV yet (" + page + ")" : station);
        return new Seen(page, station, (before == null ? 0 : before.checks()) + 1, clock.get());
    }

    // ---------------------------------------------------------------- reading BBC's pages (pure: tested on samples)

    private static final Pattern LINK = Pattern.compile(
            "<a[^>]*href=\"(/sport/football/live/[a-z0-9]+)\"[^>]*>(.*?)</a>", Pattern.DOTALL | Pattern.CASE_INSENSITIVE);
    private static final Pattern STATION = Pattern.compile("ChannelAttribution[^\"]*\"[^>]*>([^<]{2,60})<");
    /** Words that don't tell clubs apart. */
    private static final Set<String> FILLER = Set.of("fc", "afc", "the", "and", "of", "cf", "sc");
    /** Our names BBC writes differently. */
    private static final Map<String, String> BBC_NAMES = Map.of("wolverhampton", "wolves", "hotspur", "tottenham");

    /**
     * The game's live page on BBC's fixtures page ("/sport/football/live/cjr4gwnw4674t"): the link whose text has the
     * first word of both teams' names (e.g. "arsenal" and "manchester"), the one with most of their words if several
     * do (Manchester City, not Manchester United). Null if none.
     */
    static String liveLink(String html, String home, String away) {
        if (html == null) {
            return null;
        }
        List<String> h = words(home), a = words(away);
        if (h.isEmpty() || a.isEmpty()) {
            return null;
        }
        String best = null;
        int bestScore = 0;
        Matcher m = LINK.matcher(html);
        while (m.find()) {
            String text = " " + String.join(" ", words(m.group(2).replaceAll("<[^>]+>", " "))) + " ";
            if (!text.contains(" " + h.get(0) + " ") || !text.contains(" " + a.get(0) + " ")) {
                continue;
            }
            int score = 0;
            for (String w : h) {
                score += text.contains(" " + w + " ") ? 1 : 0;
            }
            for (String w : a) {
                score += text.contains(" " + w + " ") ? 1 : 0;
            }
            if (score > bestScore) {
                bestScore = score;
                best = m.group(1);
            }
        }
        return best;
    }

    /** The station BBC's media player on a game's live page names ("BBC Radio 5 Live"), or null if it has none. */
    static String station(String html) {
        if (html == null) {
            return null;
        }
        Matcher m = STATION.matcher(html);
        return m.find() ? m.group(1).trim().replace("&amp;", "&") : null;
    }

    /** "radio" for a radio station (5 Live, Sports Extra, local radio), else "tv" (BBC One, Two, iPlayer...). */
    static String kind(String station) {
        String s = station.toLowerCase(Locale.ROOT);
        return s.contains("radio") || s.contains("5 live") || s.contains("sports extra") || s.contains("sounds") ? "radio" : "tv";
    }

    /** A club's name as lower-case words, filler dropped, in BBC's spelling where it differs ("Afc Bournemouth" -> bournemouth). */
    static List<String> words(String name) {
        List<String> out = new ArrayList<>();
        for (String w : String.valueOf(name).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim().split(" ")) {
            if (!w.isEmpty() && !FILLER.contains(w)) {
                out.add(BBC_NAMES.getOrDefault(w, w));
            }
        }
        return out;
    }

    private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10))
            .followRedirects(HttpClient.Redirect.NORMAL).build();

    /** A bbc.co.uk page's HTML, or null if it couldn't be read. */
    private static String get(String url) {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(Duration.ofSeconds(15))
                    .header("User-Agent", "Mozilla/5.0 (Sports Betting Assistant; personal use)").GET().build();
            long t0 = System.nanoTime();
            HttpResponse<String> res;
            try {
                res = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            } catch (IOException e) {
                ApiCalls.record("BBC", req.uri(), 0, (System.nanoTime() - t0) / 1_000_000);
                throw e;
            }
            ApiCalls.record("BBC", req.uri(), res.statusCode(), (System.nanoTime() - t0) / 1_000_000);   // traced (the template's Tracing: DevTools Server-Timing, log)
            return res.statusCode() == 200 ? res.body() : null;
        } catch (IOException e) {
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }
}
