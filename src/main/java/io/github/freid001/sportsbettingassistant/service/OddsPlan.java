package io.github.freid001.sportsbettingassistant.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;

import io.github.clockworkcastle.steward.ActionInfo;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.EndpointCalls;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.model.actions.BetWindow;
import io.github.freid001.sportsbettingassistant.model.actions.ExtraMarkets;
import io.github.freid001.sportsbettingassistant.model.actions.Odds;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.repository.FavouritesRepository;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsEndpoints;

/**
 * What Refresh Odds fetches, decided here from the saved choices (Settings: bookmaker, Extra Markets for favourites or
 * off, the ticked markets) and what's saved: the match result for each competition with games, then one call per
 * favourite team's match with every ticked market the bookmaker offers, soonest first. Refresh Odds runs these lists,
 * and Settings' Odds API rows are Steward's calls lists of the same ones, so the rows and the run agree.
 */
@Service
public class OddsPlan {

    static final int DAYS = 30;
    /** The match result: home / draw / away and the main goals line, 1 credit each. */
    static final String MATCH_RESULT = "h2h,totals";

    /** The markets in plain words (as Settings names them). */
    static final Map<String, String> MARKETS = Map.ofEntries(
            Map.entry("h2h", "Home / Draw / Away"), Map.entry("totals", "Main goals line"),
            Map.entry("alternate_totals", "Over/Under Goals (all lines)"), Map.entry("btts", "Both Teams to Score"),
            Map.entry("double_chance", "Double Chance"), Map.entry("draw_no_bet", "Draw No Bet"),
            Map.entry("alternate_team_totals", "Team Goals"), Map.entry("correct_score", "Correct Score"),
            Map.entry("h2h_3_way_h1", "First-Half Result"), Map.entry("halftime_fulltime", "Half-Time / Full-Time"),
            Map.entry("alternate_totals_corners", "Over/Under Corners"), Map.entry("alternate_totals_cards", "Over/Under Cards"),
            Map.entry("player_shots_on_target_alternate", "Player Shots on Target (all lines)"),
            Map.entry("player_shots_on_target", "Player Shots on Target"),
            Map.entry("player_goal_scorer_anytime", "Anytime Goalscorer"), Map.entry("player_first_goal_scorer", "First Goalscorer"),
            Map.entry("player_to_score_or_assist", "To Score or Assist"));
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK).withZone(ZoneId.of("Europe/London"));

    /** One extra-markets call: a match (The Odds API's sport and event) and the markets asked. */
    public record Match(String sport, String event, String markets) {
    }

    /** The same, as a calls list names it: the event and the markets. */
    public record Listed(String event, String markets) {
    }

    private final OddsCacheService odds;
    private final SettingsService settings;
    private final FootballRepository tables;
    private final FavouritesRepository favourites;
    private final StewardEndpoints endpoints;

    public OddsPlan(OddsCacheService odds, SettingsService settings, FootballRepository tables, FavouritesRepository favourites,
                    StewardEndpoints endpoints) {
        this.odds = odds;
        this.settings = settings;
        this.tables = tables;
        this.favourites = favourites;
        this.endpoints = endpoints;
    }

    /** A market in plain words; several, comma-separated, joined. */
    public static String marketNames(String markets) {
        return String.join(", ", List.of(markets.split(",")).stream().map(m -> MARKETS.getOrDefault(m, m)).toList());
    }

    public String bookmaker() {
        return odds.bookmaker();
    }

    /** My competitions with games in the next 30 days (the others cost nothing: The Odds API has no matches for them). */
    public List<String> sports() {
        if (!settings.oddsOn()) {
            return List.of();
        }
        List<String> playing = tables.competitionsPlayingWithin(DAYS);
        return odds.tournaments().stream().filter(sport -> {
            String code = code(sport);
            return code == null || playing.isEmpty() || playing.contains(code);
        }).toList();
    }

    /** The extra markets to ask: ticked in Settings and offered by the bookmaker, in its order (none when off). */
    public List<String> markets() {
        SettingsService.RefreshOptions opts = settings.refreshOptions();
        if (!settings.oddsOn() || "off".equals(opts.scope())) {
            return List.of();
        }
        return odds.extraMarkets(bookmaker()).stream().filter(opts.markets()::contains).toList();
    }

    /** One call per favourite team's match The Odds API lists in the next 30 days, soonest first (none without markets). */
    public List<Match> extraMatches() {
        List<String> markets = markets();
        if (markets.isEmpty()) {
            return List.of();
        }
        Map<String, String> sportOf = new LinkedHashMap<>();
        odds.tournaments().forEach(sport -> Optional.ofNullable(code(sport)).ifPresent(c -> sportOf.put(c, sport)));
        String asked = String.join(",", markets);
        List<Match> out = new ArrayList<>();
        for (FootballRepository.OddsGame g : tables.upcomingOddsGames(DAYS)) {
            String sport = sportOf.get(g.competition());
            if (sport != null && (favourites.isFavourite(g.homeId()) || favourites.isFavourite(g.awayId()))) {
                out.add(new Match(sport, g.event(), asked));
            }
        }
        return out;
    }

    /** The markets a bet window asks for a followed game: the match result, the ticked markets, the main line with all lines. */
    public String betWindowMarkets() {
        if (!settings.oddsOn()) {
            return "";
        }
        List<String> out = new ArrayList<>();
        if (settings.refreshOptions().matchResult()) {
            out.add("h2h");
        }
        List<String> ticked = markets();
        out.addAll(ticked);
        if (ticked.contains("alternate_totals")) {
            out.add("totals");   // bookmakers often keep only the main goal line in-play
        }
        return String.join(",", out);
    }

    /** A match as people read it: "Arsenal v Chelsea · Sat 20 Dec" (null if it's not a saved game coming up). */
    public String matchName(String event) {
        return tables.upcomingOddsGames(DAYS).stream().filter(g -> g.event().equals(event)).findFirst()
                .map(g -> g.home() + " v " + g.away() + " · " + DAY.format(g.kickoff())).orElse(null);
    }

    /** A competition as people read it ("Premier League"). */
    public static String competitionName(String sport) {
        String code = code(sport);
        return code == null ? OddsCacheService.footballName(sport) : Competitions.NAMES.getOrDefault(code, code);
    }

    private static String code(String sport) {
        return Competitions.CODES.get(OddsCacheService.footballName(sport));
    }

    // ---- Steward's calls lists (Settings' rows, the pop-up), made afresh each time they're asked

    /** Refresh Odds' match result: one call per competition with games, 2 credits each. */
    public Calls matchResultCalls() {
        return live(() -> {
            String book = bookmaker();
            return endpoints.calls(OddsEndpoints.class, o -> o.odds(null, MATCH_RESULT, book, DAYS)).forEach("sport", sports())
                    .as(Odds.class);
        });
    }

    /** Refresh Odds' extra markets: one call per favourite team's match, a credit per market asked. */
    public Calls extraMarketsCalls() {
        Calls matched = live(() -> {
            String book = bookmaker();
            List<Listed> listed = extraMatches().stream().map(m -> new Listed(m.event(), m.markets())).toList();
            return endpoints.calls(OddsEndpoints.class, o -> o.extraMarkets(null, null, null, book)).forEach(listed)
                    .as(ExtraMarkets.class);
        });
        // and favourites' games not matched to The Odds API yet: the match result, fetched first in the same refresh,
        // matches them (ExtraMarkets is "up to": The Odds API may not list every game)
        return new Calls() {
            @Override public ActionInfo action() { return matched.action(); }
            @Override public List<Calls.Entry> calls() {
                List<Calls.Entry> all = new ArrayList<>(matched.calls());
                all.addAll(notMatchedYet());
                return all;
            }
        };
    }

    /** Favourites' games coming up in a competition with odds, not matched to an Odds API event yet: a call each, at its price. */
    List<Calls.Entry> notMatchedYet() {
        List<String> markets = markets();
        if (markets.isEmpty()) {
            return List.of();
        }
        Set<String> withOdds = new HashSet<>();
        odds.tournaments().forEach(sport -> Optional.ofNullable(code(sport)).ifPresent(withOdds::add));
        long each = new ExtraMarkets(String.join(",", markets)).cost();
        List<Calls.Entry> out = new ArrayList<>();
        for (FootballRepository.OddsGame g : tables.upcomingGamesWithoutOdds(DAYS)) {
            if (withOdds.contains(g.competition()) && (favourites.isFavourite(g.homeId()) || favourites.isFavourite(g.awayId()))) {
                out.add(new Calls.Entry(g.home() + " v " + g.away() + " · " + DAY.format(g.kickoff()),
                        "found at The Odds API by the match result first", Competitions.NAMES.getOrDefault(g.competition(), g.competition()), true, null, each));
            }
        }
        return out;
    }

    /**
     * A followed game's bet windows: one call per window picked, each with every market it asks, so the list's total is
     * what a match costs (none with the odds, live odds or data refresh off).
     */
    public Calls betWindowCalls() {
        return live(() -> {
            String book = bookmaker(), markets = betWindowMarkets();
            boolean live = settings.liveOdds() && settings.liveRefreshMinutes() > 0;
            int windows = live && !markets.isEmpty() ? settings.betWindows().size() : 0;
            return endpoints.calls(OddsEndpoints.class, o -> o.betWindow(null, null, null, book, null))
                    .forEach("markets", List.of(markets)).times(windows).as(BetWindow.class);
        });
    }

    /** A calls list made afresh from the saved choices each time it's read. */
    private static Calls live(Supplier<EndpointCalls> make) {
        return new Calls() {
            @Override public ActionInfo action() { return make.get().action(); }
            @Override public List<Calls.Entry> calls() { return make.get().calls(); }
        };
    }

    // ---- the run

    /**
     * Refresh Odds as decided here: the match result (unless What Fits left it out), then the extra markets for the
     * soonest matches that fit in {@code credits} (What Fits, Steward's units; null: all), each tournament's matches in
     * one go. Failed or empty answers keep what's saved (OddsCacheService).
     */
    public OddsAnswers.OddsRefreshed refresh(boolean matchResult, Integer credits) {
        List<OddsAnswers.Refreshed> results = matchResult && settings.oddsOn()
                ? odds.refreshAll(MATCH_RESULT, bookmaker(), DAYS) : List.of();
        List<Match> matches = extraMatches();                    // after the match results: their events are matched to games
        if (credits != null) {
            List<Match> fit = new ArrayList<>();
            long left = credits;
            for (Match m : matches) {
                long cost = new ExtraMarkets(m.markets()).cost();   // its price, as Steward has it
                if (cost > left) {
                    break;
                }
                fit.add(m);
                left -= cost;
            }
            matches = fit;
        }
        Map<String, List<String>> bySport = new LinkedHashMap<>();
        matches.forEach(m -> bySport.computeIfAbsent(m.sport(), k -> new ArrayList<>()).add(m.event()));
        List<String> markets = markets();
        List<OddsAnswers.Extras> extras = new ArrayList<>();
        bySport.forEach((sport, ids) -> extras.add(odds.refreshExtras(sport, DAYS, bookmaker(), markets, ids)));
        return new OddsAnswers.OddsRefreshed(results, extras);
    }
}
