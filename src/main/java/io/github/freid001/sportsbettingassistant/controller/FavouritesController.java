package io.github.freid001.sportsbettingassistant.controller;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.TeamNames;
import io.github.freid001.sportsbettingassistant.repository.FavouritesRepository;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Favourite teams, saved in the favourites table so they survive restarts.
 * GET /api/football/favourites           your favourites
 * PUT /api/football/favourites           {"teams":[{name, shortName, tla, crest, type}...]} save them
 * GET /api/football/favourites/options   teams to choose from: clubs from the saved
 *                                        results (no API calls) and national teams
 */
@Tag(name = "Favourites", description = "Favourite teams: kept when the data is cleared. Their games come first and can be refreshed on their own.")
@RestController
@RequestMapping("/api/football/favourites")
public class FavouritesController {

    /** Club competitions in the saved results, in the order shown in the pop-up. */
    private static final String[][] CLUB_COMPS = {
        {"PL", "Premier League"}, {"ELC", "Championship"}, {"EL1", "League One"}, {"PD", "La Liga"}, {"BL1", "Bundesliga"},
        {"SA", "Serie A"}, {"FL1", "Ligue 1"}, {"DED", "Eredivisie"}, {"PPL", "Primeira Liga"},
        {"CL", "Other Champions League clubs"}};

    /** National teams always offered, even if they aren't in any saved tournament. */
    private static final String[] NATIONS = {
        "England", "Scotland", "Wales", "Northern Ireland", "Republic of Ireland", "France", "Germany", "Spain",
        "Italy", "Portugal", "Netherlands", "Belgium", "Croatia", "Denmark", "Switzerland", "Austria", "Poland",
        "Sweden", "Norway", "Serbia", "Turkey", "Ukraine", "Czechia", "Hungary", "Greece", "Romania", "Slovakia",
        "Slovenia", "Albania", "Georgia", "Finland", "Iceland", "Israel", "Bosnia and Herzegovina", "Brazil",
        "Argentina", "Uruguay", "Colombia", "USA", "Mexico", "Canada", "Japan", "South Korea", "Australia",
        "Morocco", "Senegal", "Nigeria"};

    private final Store store;
    private final FavouritesRepository favourites;
    private final FootballRepository tables;

    @Autowired
    public FavouritesController(Store store, FavouritesRepository favourites, FootballRepository tables) {
        this.store = store;
        this.favourites = favourites;
        this.tables = tables;
    }

    /** Tests: on this Store. */
    public FavouritesController(Store store, FootballRepository tables) {
        this(store, new FavouritesRepository(JdbcClient.create(store.dataSource())), tables);
    }

    // ---------------------------------------------------------------- what the API takes and answers (Jackson: JSON)

    /** A team: a favourite, or one to choose from. */
    @Schema(description = "A team: a favourite, or one to choose from")
    public record Team(
            @Schema(description = "Our team id (null: a nation with no saved team)", example = "57") Long id,
            @Schema(example = "Arsenal FC") String name,
            @Schema(example = "Arsenal") String shortName,
            @Schema(example = "ARS") String tla,
            @Schema(description = "Its badge's address", example = "https://crests.football-data.org/57.png") String crest,
            @Schema(description = "club or international", example = "club") String type) {
    }

    /** Your favourites, in order. */
    public record Teams(List<Team> teams) {
    }

    /** Teams to choose from, under a heading (a league, or International). */
    public record Group(@Schema(example = "Premier League") String label, List<Team> teams) {
    }

    public record Groups(List<Group> groups) {
    }

    // ---------------------------------------------------------------- the API

    @Operation(summary = "Your favourite teams", description = "In your order, with each team's names and badge.")
    @GetMapping
    public ApiAnswer<Teams> get() {
        return ApiAnswer.of(new Teams(favourites()));
    }

    @Operation(summary = "Save your favourite teams", description = "Replaces the list, in this order. A team is kept by its id "
            + "when we have it saved (its names and badge come from there), else by its name (a nation).")
    @PutMapping
    public ApiAnswer<Teams> save(@RequestBody Teams body) {
        List<FavouritesRepository.NewFavourite> teams = new ArrayList<>();
        for (Team t : body == null || body.teams() == null ? List.<Team>of() : body.teams()) {
            if (t == null) {
                continue;
            }
            boolean known = t.id() != null && t.id() >= 0 && favourites.teamExists(t.id());
            String name = t.name() == null || t.name().isBlank() ? null : t.name();
            if (known || name != null) {
                teams.add(new FavouritesRepository.NewFavourite(known ? t.id() : null,   // a saved team: by its id
                        known ? null : name,                                           // a nation with no saved team: by name
                        t.type()));
            }
        }
        store.transaction(() -> favourites.replaceAll(teams));
        return get();
    }

    /** Teams to choose from, built from the saved results (quick: one query per competition). */
    @Operation(summary = "Teams to choose from", description = "Clubs from the saved results, by league, and national teams. No API calls.")
    @GetMapping("/options")
    public ApiAnswer<Groups> options() {
        Map<String, Team> seen = new LinkedHashMap<>();
        List<Group> groups = new ArrayList<>();
        for (String[] comp : CLUB_COMPS) {
            List<Team> teams = teamsIn(comp[0], "club", seen);
            if (!teams.isEmpty()) {
                groups.add(new Group(comp[1], teams));
            }
        }
        List<Team> nations = new ArrayList<>();
        nations.addAll(teamsIn("EC", "international", seen));
        nations.addAll(teamsIn("WC", "international", seen));
        for (String n : NATIONS) {
            if (!seen.containsKey(key(n))) {
                Team t = new Team(null, n, n, null, null, "international");
                seen.put(key(n), t);
                nations.add(t);
            }
        }
        nations.sort((x, y) -> String.valueOf(x.name()).compareTo(String.valueOf(y.name())));
        groups.add(new Group("International", nations));
        return ApiAnswer.of(new Groups(groups));
    }

    /**
     * Favourites kept by name (saved before favourites had team ids, or a nation with no saved team then) that are
     * clearly one saved team now: kept by its id from then on.
     */
    private void matchNames() {
        List<FavouritesRepository.ByName> byName = favourites.byName();
        List<FavouritesRepository.TeamName> teams = byName.isEmpty() ? List.of() : favourites.teamNames();
        for (FavouritesRepository.ByName f : byName) {
            Long best = null;
            int bestScore = 1, alike = 0;
            for (FavouritesRepository.TeamName t : teams) {
                int score = Math.max(TeamNames.similar(f.name(), t.name()),
                        TeamNames.similar(f.name(), t.shortName()));
                if (score > bestScore) {
                    best = t.id();
                    bestScore = score;
                    alike = 1;
                } else if (score == bestScore && best != null) {
                    alike++;
                }
            }
            if (best != null && alike == 1 && !favourites.isFavourite(best)) {
                favourites.link(f.position(), best);
            }
        }
    }

    private List<Team> favourites() {
        matchNames();
        return favourites.all().stream().map(f -> new Team(f.teamId(), f.name(), f.shortName(), f.tla(), f.crest(), f.type())).toList();
    }

    /** Teams that played in a competition and aren't already listed under another group. */
    private List<Team> teamsIn(String code, String type, Map<String, Team> seen) {
        List<Team> out = new ArrayList<>();
        for (Map<String, Object> t : tables.teamsPlayingIn(code)) {
            String name = text(t.get("name"));
            if (name == null || seen.containsKey(key(name))) {
                continue;
            }
            Team team = new Team((Long) t.get("id"), name, text(t.get("shortName")), text(t.get("tla")),
                    text(t.get("crest")), type);
            seen.put(key(name), team);
            out.add(team);
        }
        return out;
    }

    private static String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT).trim();
    }
}
