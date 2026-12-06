package io.github.freid001.sportsbettingassistant.service;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Service;

import io.github.clockworkcastle.steward.Breakdown;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FavouritesRepository;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * The Odds API's calls as Steward breakdowns (call-breakdown): what Settings' Odds API rows open. From Settings and
 * what's saved (no calls): Refresh Odds' match result (each competition: home / draw / away and the main goals line,
 * a credit each), its extra markets (each favourite team's match in the next 30 days × each ticked market) and a bet
 * window (each market it fetches, as LiveOddsAtPoints asks for them).
 */
@Service
public class OddsBreakdowns {

    /** The extra markets in plain words (as Settings names them). */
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

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
            .withZone(ZoneId.of("Europe/London"));

    private final OddsCacheService odds;
    private final SettingsService settings;
    private final FootballRepository tables;
    private final FavouritesRepository favourites;

    public OddsBreakdowns(OddsCacheService odds, SettingsService settings, FootballRepository tables,
                          FavouritesRepository favourites) {
        this.odds = odds;
        this.settings = settings;
        this.tables = tables;
        this.favourites = favourites;
    }

    static String market(String key) {
        return MARKETS.getOrDefault(key, key);
    }

    /** Refresh Odds' match result: per competition switched on, 2 calls (home / draw / away, the main goals line). */
    public List<Breakdown.Call> matchResult() {
        List<Breakdown.Call> out = new ArrayList<>();
        if (!settings.oddsOn()) {
            return out;
        }
        List<String> playing = tables.competitionsPlayingWithin(30);
        for (String sport : odds.tournaments()) {
            String code = Competitions.CODES.get(OddsCacheService.footballName(sport));
            String name = code == null ? OddsCacheService.footballName(sport) : Competitions.NAMES.getOrDefault(code, code);
            // out of season (no games in the next 30 days): it costs nothing (The Odds API has no matches for it)
            boolean games = code == null || playing.isEmpty() || playing.contains(code);
            for (String m : List.of("h2h", "totals")) {
                out.add(new Breakdown.Call(name + " · " + market(m), "every match's price, for the value check", name,
                        games, games ? null : "no games in the next 30 days"));
            }
        }
        return out;
    }

    /** Refresh Odds' extra markets: each ticked market the bookmaker offers, for each favourite team's match. */
    public List<Breakdown.Call> extraMarkets() {
        List<Breakdown.Call> out = new ArrayList<>();
        SettingsService.RefreshOptions opts = settings.refreshOptions();
        if (!settings.oddsOn() || "off".equals(opts.scope())) {
            return out;
        }
        List<String> offered = odds.extraMarkets(odds.bookmaker());
        List<String> ticked = opts.markets().stream().filter(offered::contains).toList();
        for (FootballRepository.UpcomingGame g : tables.upcomingGames(30)) {
            if (!favourites.isFavourite(g.homeId()) && !favourites.isFavourite(g.awayId())) {
                continue;
            }
            String match = g.home() + " v " + g.away() + " · " + DAY.format(g.kickoff());
            for (String m : ticked) {
                out.add(new Breakdown.Call(market(m), "a favourite team's match", match, true));
            }
        }
        return out;
    }

    /** A bet window in a followed game: the match result if ticked, each ticked extra market, the main goals line with all lines. */
    public List<Breakdown.Call> betWindow() {
        List<Breakdown.Call> out = new ArrayList<>();
        if (!settings.oddsOn()) {
            return out;
        }
        SettingsService.RefreshOptions opts = settings.refreshOptions();
        List<String> offered = odds.extraMarkets(odds.bookmaker());
        if (opts.matchResult()) {
            out.add(new Breakdown.Call(market("h2h"), "the in-play price at this point of the game", null, true));
        }
        if (!"off".equals(opts.scope())) {
            List<String> ticked = opts.markets().stream().filter(offered::contains).toList();
            ticked.forEach(m -> out.add(new Breakdown.Call(market(m), "the in-play price at this point of the game", null, true)));
            if (ticked.contains("alternate_totals")) {
                out.add(new Breakdown.Call(market("totals"), "bookmakers often keep only the main goal line in-play", null, true));
            }
        }
        return out;
    }
}
