package io.github.freid001.sportsbettingassistant.controller;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseBody;
import org.springframework.web.ErrorResponseException;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Items;
import io.github.clockworkcastle.quartermaster.api.Meta;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.TeamLogoService;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsIds;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/** Football page: every upcoming match in my tournaments, from the local cache. */
@Tag(name = "Football", description = "The Football page: my tournaments, their games with saved odds, team crests, and refreshing odds.")
@Controller
public class FootballController {

    private final OddsCacheService cache;
    private final TeamLogoService logos;

    /** One of my tournaments: its name, its sport key, and whether it has games saved to list. */
    public record Tournament(@Schema(example = "EPL") String name,
                             @Schema(description = "The Odds API's sport key", example = "soccer_epl") String key,
                             @Schema(description = "It has games saved (Refresh Matches saves them)") boolean cached) {
    }

    public FootballController(OddsCacheService cache, TeamLogoService logos) {
        this.cache = cache;
        this.logos = logos;
    }

    /** Team crests for a tournament (saved after the first call). Empty list if not available. */
    @Operation(summary = "Team crests for a tournament", description = "Saved after the first call. An empty list if none are available.", parameters = {@Parameter(name = "tournament", description = "The tournament key", example = "epl")})
    @GetMapping("/api/football/teams/{tournament}")
    @ResponseBody
    public ApiAnswer<JsonNode> teams(@PathVariable String tournament,
                                     @RequestParam(defaultValue = "false") boolean refresh) {
        String body = logos.teams(OddsIds.safe(tournament), refresh).orElse("{\"teams\":[]}");
        return ApiAnswer.of(JsonMapper.shared().readTree(body));   // GOAL API's teams for now: our own records in part 2
    }

    @GetMapping("/football")
    public String page() {
        return "betting/football";
    }

    private GameRepository games;   // our games: an old link (The Odds API's id) goes to its game's page

    @Autowired(required = false)
    public void setGames(GameRepository games) {
        this.games = games;
    }

    /**
     * Match page: our main page for everything about one match. Data is loaded by the page itself. id: our game id;
     * an old link with The Odds API's id goes to its game's page (a match no game is matched to keeps its odds id).
     */
    @GetMapping("/football/match/{id}")
    public String match(@PathVariable String id, Model model) {
        OddsIds.safe(id);
        if (games != null && !id.matches("\\d+")) {
            Optional<Long> game = games.game(GameRepository.ODDS, id);
            if (game.isPresent()) {
                return "redirect:/football/match/" + game.get();
            }
        }
        model.addAttribute("matchId", id);
        return "betting/football-match";
    }

    /**
     * The Football page's matches for one tournament (sport key): GOAL API's games with their saved odds (see
     * OddsCacheService.readGames). Free. 404 if it has nothing to list.
     */
    @Operation(summary = "A tournament's games", description = "GOAL API's games with their saved odds, as the Football page lists them. Free. 404 if there's nothing to list.", parameters = {@Parameter(name = "sport", description = "The Odds API's sport key", example = "soccer_epl")})
    @GetMapping("/api/football/games/{sport}")
    @ResponseBody
    public ApiAnswer<SavedOdds> games(@PathVariable String sport, @RequestParam(defaultValue = "30") int days) {
        SavedOdds saved = cache.readGames(sport, days).orElseThrow(() -> new ErrorResponseException(HttpStatus.NOT_FOUND,
                ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "No matches for " + sport + " yet."), null));
        return ApiAnswer.of(saved, OddsMeta.saved(cache, saved, false));
    }

    /** My tournaments: our name, the API key used to read its cache, and whether it has been cached. */
    @Operation(summary = "My tournaments", description = "Each one's name, its sport key, and whether it has saved odds yet.")
    @GetMapping("/api/football/tournaments")
    @ResponseBody
    public ApiAnswer<Items<Tournament>> tournaments() {
        return ApiAnswer.of(Items.of(cache.tournaments().stream()
                .map(key -> new Tournament(OddsCacheService.footballName(key), key, cache.hasGames(key))).toList()));
    }

    /**
     * "Also fetch all markets": for every saved match kicking off within {@code days}, one request for the extra
     * markets ticked in the pop-up (BTTS, goals lines, corners, cards, player shots...), comma-separated; all of
     * odds-api.extra-markets if none given. {@code ids} limits it to those matches (the pop-up's "Favourites'
     * matches"); all matches if not given. 1 credit per market the bookmaker returns per match.
     */
    @Operation(summary = "Refresh the extra markets", description = "For each saved match kicking off within days: one request for the extra markets (BTTS, goal lines, corners, cards, player shots...). Costs 1 Odds API credit per market the bookmaker returns, per match.", parameters = {@Parameter(name = "markets", description = "Comma-separated (blank: all configured)", example = "btts,alternate_totals"), @Parameter(name = "days", description = "Matches kicking off within this many days", example = "3"), @Parameter(name = "ids", description = "Only these matches (blank: all)")})
    @PostMapping("/api/football/refresh-markets")
    @ResponseBody
    public ApiAnswer<Items<OddsAnswers.Extras>> refreshMarkets(@RequestParam(defaultValue = "30") int days,
                                                           @RequestParam(defaultValue = "skybet") String bookmaker,
                                                           @RequestParam(required = false) String markets,
                                                           @RequestParam(required = false) String ids) {
        List<String> picked = markets == null || markets.isBlank() ? cache.extraMarkets(bookmaker)
                : List.of(markets.replaceAll("\\s", "").split(","));
        Set<String> only = ids == null ? null : ids.isBlank() ? Set.of() : new HashSet<>(List.of(ids.replaceAll("\\s", "").split(",")));
        List<OddsAnswers.Extras> out = new ArrayList<>();
        for (String sport : cache.cachedSports()) {
            if (cache.tournaments().contains(sport) && cache.hasFixtures(sport)) {
                out.add(cache.refreshExtras(sport, days, bookmaker, picked, only));
            }
        }
        Meta meta = OddsMeta.spent(cache, out.stream().mapToInt(OddsAnswers.Extras::credits).sum());
        for (OddsAnswers.Extras x : out) {
            meta = meta.warn(x.stopped());   // e.g. "Stopped: no credits left"
        }
        return ApiAnswer.of(Items.of(out), meta);
    }

    /** Refresh all my tournaments (inactive ones are skipped for free). */
    @Operation(summary = "Refresh Odds for all my tournaments", description = "Tournaments with no games coming up are skipped for free. Costs Odds API credits.")
    @PostMapping("/api/football/refresh")
    @ResponseBody
    public ApiAnswer<Items<OddsAnswers.Refreshed>> refresh(@RequestParam(defaultValue = "h2h,totals") String markets,
                                                           @RequestParam(defaultValue = "skybet") String bookmakers,
                                                           @RequestParam(defaultValue = "30") int days) {
        var done = cache.refreshAll(markets, bookmakers, days);
        return ApiAnswer.of(Items.of(done), OddsMeta.spent(cache, done.stream().mapToInt(OddsAnswers.Refreshed::credits).sum()));
    }
}
