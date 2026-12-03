package io.github.freid001.sportsbettingassistant.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.ui.ExtendedModelMap;

import io.github.clockworkcastle.quartermaster.json.Json;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.service.OddsCacheService;
import io.github.freid001.sportsbettingassistant.service.TeamLogoService;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;
import io.github.freid001.sportsbettingassistant.model.odds.GameOdds;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;

class FootballControllerTest {

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    FootballRepository tables;
    OddsCacheService odds;
    FootballController controller;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        MockEnvironment env = new MockEnvironment()
                .withProperty("football.tournaments[0]", "epl")
                .withProperty("football.tournaments[1]", "fifa_world_cup");
        tables = new FootballRepository(store);
        odds = new OddsCacheService(new TheOddsApiOdds(new OddsApiClient("k", api.url())), store, env);
        controller = new FootballController(odds, new TeamLogoService(new GoalStats(new GoalApiClient("", api.url()), tables, store), tables));
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void pagesAndTheMatchIdGoToTheTemplate() {
        assertThat(controller.page()).isEqualTo("betting/football");
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.match("abc123", model)).isEqualTo("betting/football-match");
        assertThat(model.get("matchId")).isEqualTo("abc123");
        assertThatThrownBy(() -> controller.match("../x", new ExtendedModelMap())).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @SuppressWarnings("unchecked")
    void theListIsGoalApisGamesUnderOurIdsWithTheirOddsAndOldLinksGoToTheGame() {
        String ko = Instant.now().plus(Duration.ofDays(2)).truncatedTo(ChronoUnit.SECONDS).toString();
        String ko2 = Instant.now().plus(Duration.ofDays(3)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "SCHEDULED", "{\"matches\":["
                + "{\"id\":101,\"utcDate\":\"" + ko + "\",\"status\":\"SCHEDULED\",\"homeTeam\":{\"id\":57,\"name\":\"Arsenal FC\"},"
                + "\"awayTeam\":{\"id\":61,\"name\":\"Chelsea FC\"}},"
                + "{\"id\":102,\"utcDate\":\"" + ko2 + "\",\"status\":\"SCHEDULED\",\"homeTeam\":{\"id\":73,\"name\":\"Tottenham Hotspur FC\"},"
                + "\"awayTeam\":{\"id\":341,\"name\":\"Leeds United FC\"}}]}");
        GameRepository games = new GameRepository(store);
        long arsenal = games.game(GameRepository.GOAL_NUMBER, "101").orElseThrow(), spurs = games.game(GameRepository.GOAL_NUMBER, "102").orElseThrow();
        api.answer("/sports/soccer_epl/odds", 200, "[{\"id\":\"e1\",\"sport_title\":\"EPL\",\"commence_time\":\"" + ko + "\","
                + "\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[{\"key\":\"skybet\",\"title\":\"Sky Bet\","
                + "\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8}]}]}]}]", Map.of("x-requests-last", "1"));
        odds.refresh("soccer_epl", "h2h", "skybet", 30);
        games.alsoKnownAs(arsenal, GameRepository.ODDS, "e1");

        var list = controller.games("soccer_epl", 30).data().events();
        assertThat(list).extracting(GameOdds::id).containsExactly(String.valueOf(arsenal), String.valueOf(spurs));
        assertThat(list.get(0).oddsId()).isEqualTo("e1");
        assertThat(list.get(0).homeName()).isEqualTo("Arsenal");                                    // the odds provider's names (its prices)
        assertThat(list.get(0).bookmakers()).hasSize(1);
        assertThat(list.get(1).oddsId()).isNull();                                                  // no odds yet: still listed
        assertThat(list.get(1).homeName()).isEqualTo("Tottenham Hotspur FC");
        assertThat(json(controller.games("soccer_epl", 30))).contains("\"gameId\":" + arsenal).doesNotContain("game_id")
                .contains("\"source\":\"The Odds API\"")   // meta: asOf (when fetched), then source
                .contains("\"homeName\":\"Arsenal\"").contains("\"prices\":[{\"name\":\"Arsenal\",\"price\":1.8}]")
                .doesNotContain("home_team\"").doesNotContain("commence_time").doesNotContain("outcomes");
        assertThat(controller.tournaments().data().items()).filteredOn(t -> "soccer_epl".equals(t.key())).first()
                .satisfies(t -> assertThat(t.cached()).isTrue());

        controller.setGames(games);
        assertThat(controller.match("e1", new ExtendedModelMap())).isEqualTo("redirect:/football/match/" + arsenal);   // an old link
        ExtendedModelMap model = new ExtendedModelMap();
        assertThat(controller.match(String.valueOf(arsenal), model)).isEqualTo("betting/football-match");
        assertThat(model.get("matchId")).isEqualTo(String.valueOf(arsenal));
    }

    @Test
    void tournamentsSayWhichHaveGoalApiGamesToList() throws Exception {
        odds.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h", "skybet", 2, List.of());   // odds alone: not listed
        assertThat(controller.tournaments().data().items()).extracting(t -> t.name() + ":" + t.cached())
                .containsExactly("epl:false", "fifa_world_cup:false");
        String ko = Instant.now().plus(Duration.ofDays(1)).truncatedTo(ChronoUnit.SECONDS).toString();
        tables.saveMatches("PL", "SCHEDULED", "{\"matches\":[{\"id\":201,\"utcDate\":\"" + ko + "\",\"status\":\"SCHEDULED\","
                + "\"homeTeam\":{\"id\":57,\"name\":\"Arsenal FC\"},\"awayTeam\":{\"id\":61,\"name\":\"Chelsea FC\"}}]}");
        assertThat(controller.tournaments().data().items()).extracting(t -> t.name() + ":" + t.cached())
                .containsExactly("epl:true", "fifa_world_cup:false");                          // GOAL API's games: listed
    }

    @Test
    void crestsComeFromTheSavedListOrAnEmptyOne() throws Exception {
        assertThat(json(controller.teams("epl", false))).isEqualTo("{\"data\":{\"teams\":[]}}");
        tables.saveTeams("PL", "{\"teams\":[{\"id\":57,\"name\":\"Arsenal FC\",\"crest\":\"c.png\",\"area\":{\"name\":\"England\"}}]}");
        assertThat(json(controller.teams("epl", false))).isEqualTo(
                "{\"data\":{\"teams\":[{\"id\":57,\"name\":\"Arsenal FC\",\"shortName\":null,\"tla\":null,\"crest\":\"c.png\","
                + "\"area\":{\"name\":\"England\"}}]}}");
    }

    @Test
    void refreshRefreshesEveryTournament() {
        api.answer("/sports", 200, "[]");
        assertThat(controller.refresh("h2h", "skybet", 30).data().items()).extracting(OddsAnswers.Refreshed::status).contains("inactive");
    }

    @Test
    void allMarketsRunsForEachTournamentWithFixtures() {
        odds.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h", "skybet", 2, TheOddsApiOdds.matches("[{\"id\":\"e1\",\"commence_time\":\""
                + Instant.now().plusSeconds(86400).truncatedTo(ChronoUnit.SECONDS) + "\"}]", "soccer_epl"));
        odds.save("soccer_fifa_world_cup", "2026-11-19T12:00:00Z", 30, "h2h", "skybet", 0, List.of());   // no fixtures: skipped
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "400"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{}", Map.of("x-requests-last", "0"));
        String body = json(controller.refreshMarkets(30, "skybet", null, null));
        assertThat(body).startsWith("{\"data\":{\"items\":[{\"sport\":\"soccer_epl\",\"bookmaker\":\"skybet\",\"matches\":1,\"credits\":0")
                .doesNotContain("world_cup")
                .contains("\"meta\":{\"source\":\"The Odds API\",\"usage\":{\"spent\":0");   // what it spent
        assertThat(api.last().query()).contains("markets=" + String.join(",", odds.extraMarkets("skybet")));
        controller.refreshMarkets(30, "skybet", "btts, alternate_totals", null);   // just the ticked ones
        assertThat(api.last().query()).contains("markets=btts,alternate_totals&");
        assertThat(controller.refreshMarkets(30, "skybet", "btts", "e9").data().items().get(0).matches()).isZero();   // favourites only
        assertThat(controller.refreshMarkets(30, "skybet", "btts", "").data().items().get(0).matches()).isZero();
    }
}
