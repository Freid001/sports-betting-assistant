package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.support.Db;

/** Favourites: the team list for the pop-up, and saving favourites so they survive a restart. */
class FavouritesControllerTest {

    @TempDir
    Path tmp;
    Store store;
    FootballRepository tables;

    @AfterEach
    void closeStore() {
        store.close();
    }

    @BeforeEach
    void savedResults() {
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        matches("PL", "FINISHED", team("Tottenham Hotspur FC", "Tottenham", "TOT"), team("Ipswich Town FC", "Ipswich Town", "IPS"));
        // Spurs also play in the Champions League: listed once, under the Premier League
        matches("CL", "FINISHED", team("Tottenham Hotspur FC", "Tottenham", "TOT"), team("FC Bayern München", "Bayern", "FCB"));
        matches("EC", "FINISHED", team("England", "England", "ENG"), team("Spain", "Spain", "ESP"));
    }

    private static String team(String name, String shortName, String tla) {
        return "{\"id\":" + Math.abs(name.hashCode()) + ",\"name\":\"" + name + "\",\"shortName\":\"" + shortName + "\",\"tla\":\"" + tla
                + "\",\"crest\":\"https://crests.example/" + tla + ".png\"}";
    }

    private int matchId = 1;

    /** Saves results as Refresh Matches would. */
    private void matches(String code, String status, String home, String away) {
        // (a game needs its kick-off: that's how the same game from another source is recognised)
        saved(code, status, "{\"matches\":[{\"id\":" + (matchId++) + ",\"utcDate\":\"2026-11-" + (10 + matchId) + "T15:00:00Z\",\"status\":\"" + status + "\",\"homeTeam\":"
                + home + ",\"awayTeam\":" + away + "}]}");
    }

    private void saved(String code, String status, String json) {
        tables.saveMatches(code, status, json);
    }

    private FavouritesController controller() {
        return new FavouritesController(store, tables);
    }

    private static Map<String, List<String>> groups(FavouritesController.Groups groups) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        for (FavouritesController.Group g : groups.groups()) {
            out.put(g.label(), g.teams().stream().map(FavouritesController.Team::name).toList());
        }
        return out;
    }

    private static FavouritesController.Team pick(Long id, String name) {
        return new FavouritesController.Team(id, name, name, null, null, null);
    }

    @Test
    void clubsAreGroupedByLeagueAndListedOnce() {
        Map<String, List<String>> g = groups(controller().options().data());
        assertThat(g.get("Premier League")).containsExactly("Ipswich Town FC", "Tottenham Hotspur FC");
        assertThat(g.get("Other Champions League clubs")).containsExactly("FC Bayern München");
    }

    @Test
    void nationalTeamsIncludeOnesNotInAnySavedTournament() {
        List<String> nations = groups(controller().options().data()).get("International");
        assertThat(nations).contains("England", "Spain", "Wales", "Scotland");
        assertThat(nations).doesNotHaveDuplicates();
    }

    @Test
    void teamListUpdatesWhenRefreshStatsSavesNewResults() {
        FavouritesController c = controller();
        assertThat(groups(c.options().data()).get("Premier League")).doesNotContain("Sunderland AFC");
        matches("PL", "SCHEDULED", team("Sunderland AFC", "Sunderland", "SUN"), team("Ipswich Town FC", "Ipswich Town", "IPS"));
        assertThat(groups(c.options().data()).get("Premier League")).contains("Sunderland AFC");
    }

    @Test
    void favouritesAreSavedAndSurviveARestart() {
        long spurs = Math.abs("Tottenham Hotspur FC".hashCode());
        controller().save(new FavouritesController.Teams(List.of(pick(spurs, "Tottenham Hotspur FC"), pick(null, "Wales"),
                pick(null, null))));   // (the last: no id, no name: skipped)
        // a saved team by its id (its name and crest come from teams), a nation with no saved team by its name
        assertThat(Db.query(store, "SELECT COALESCE(team_id, name) FROM favourites ORDER BY position", rs -> rs.getString(1)))
                .containsExactly(String.valueOf(spurs), "Wales");

        store.close();                                   // restart: reopen the same database file
        store = TempStore.in(tmp);
        tables = new FootballRepository(store);
        List<FavouritesController.Team> teams = controller().get().data().teams();
        assertThat(teams).extracting(FavouritesController.Team::name).containsExactly("Tottenham Hotspur FC", "Wales");
        assertThat(teams.get(0).crest()).isEqualTo("https://crests.example/TOT.png");
        assertThat(teams.get(0).id()).isEqualTo(spurs);
    }

    @Test
    void noFavouritesYetIsAnEmptyList() {
        assertThat(controller().get().data().teams()).isEmpty();
    }

    @Test
    void damagedOrOddSavedResultsAreSkipped() {
        saved("ELC", "FINISHED", "{broken");
        saved("BL1", "FINISHED", "{\"matches\":[\"x\",{\"homeTeam\":{\"shortName\":\"No name\"},\"awayTeam\":\"x\"}]}");
        saved("SA", "FINISHED", "{\"matches\":\"none\"}");
        Map<String, List<String>> g = groups(controller().options().data());
        assertThat(g).doesNotContainKeys("Championship", "Bundesliga", "Serie A");
        assertThat(g).containsKey("Premier League");
    }

    @Test
    void savingWithoutATeamsListSavesNone() {
        assertThat(controller().save(new FavouritesController.Teams(null)).data().teams()).isEmpty();
        assertThat(controller().save(null).data().teams()).isEmpty();
        assertThat(controller().get().data().teams()).isEmpty();
    }

}
