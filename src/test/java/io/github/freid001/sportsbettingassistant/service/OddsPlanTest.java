package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;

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
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.Calls;
import io.github.clockworkcastle.steward.Priority;
import io.github.freid001.sportsbettingassistant.config.ApiCallNames;
import io.github.freid001.sportsbettingassistant.repository.FavouritesRepository;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** odds-calls-from-steward: what Refresh Odds fetches, decided on the server; Settings' rows are Steward's lists of it. */
class OddsPlanTest {

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    SettingsService settings;
    FavouritesRepository favourites;
    OddsCache.Wired wired;
    OddsPlan plan;
    Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        settings = SettingsService.on(store);
        favourites = new FavouritesRepository(JdbcClient.create(store.dataSource()));
        wired = OddsCache.wired(api, store, new MockEnvironment().withProperty("football.tournaments[0]", "epl")
                .withProperty("football.tournaments[1]", "uefa_champs_league")
                .withProperty("odds-api.bookmakers.skybet", "btts,alternate_totals"), OddsCache.steward());
        wired.odds().setSettings(settings);
        FootballRepository tables = new FootballRepository(store);
        wired.endpoints().useNames(new ApiCallNames(tables));
        plan = new OddsPlan(wired.odds(), settings, tables, favourites, wired.endpoints());
        // Arsenal (a favourite) v Chelsea in 3 days, Spurs v Fulham in 4: Premier League games The Odds API lists (e1, e2)
        Db.update(store, "INSERT INTO teams (id, name) VALUES (1, 'Arsenal'), (2, 'Chelsea'), (3, 'Spurs'), (4, 'Fulham')");
        Db.update(store, "INSERT INTO games (id, competition, kickoff_at, home_team_id, away_team_id, status) VALUES "
                + "(1, 'PL', ?, 1, 2, 'SCHEDULED'), (2, 'PL', ?, 3, 4, 'SCHEDULED')", at(3).toString(), at(4).toString());
        Db.update(store, "INSERT INTO game_sources (source, source_id, game_id) VALUES ('odds', 'e1', 1), ('odds', 'e2', 2)");
        favourites.replaceAll(List.of(new FavouritesRepository.NewFavourite(1L, "Arsenal", "club")));
        settings.setRefreshOptions(true, "favs", List.of("btts", "alternate_totals", "correct_score"));   // correct score: not Sky Bet's
    }

    private Instant at(int days) {
        return now.plus(Duration.ofDays(days));
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void theMatchResultIsOneCallPerCompetitionWithGamesAt2Credits() {
        Calls.Breakdown a = plan.matchResultCalls().breakdown(wired.steward());
        assertThat(a.action()).isEqualTo("odds");
        assertThat(a.calls()).extracting(Calls.Line::label).containsExactly("Premier League · match odds");   // none in the Champions League
        assertThat(plan.matchResultCalls().action().estimatedCost().total(1)).as("h2h and totals").isEqualTo(2);
        assertThat(api.total()).as("no calls").isZero();
    }

    @Test
    void extraMarketsAreOneCallPerFavouritesMatchWithEveryTickedOfferedMarket() {
        Calls.Breakdown a = plan.extraMarketsCalls().breakdown(wired.steward());
        assertThat(a.action()).isEqualTo("extra-markets");
        assertThat(a.calls()).extracting(Calls.Line::label)
                .containsExactly(plan.matchName("e1") + " · Both Teams to Score, Over/Under Goals (all lines)");
        assertThat(plan.matchName("e1")).startsWith("Arsenal v Chelsea · ");
        assertThat(plan.extraMarketsCalls().action().estimatedCost().total(1)).as("2 markets").isEqualTo(2);
        settings.setRefreshOptions(true, "off", List.of("btts"));
        assertThat(plan.extraMarketsCalls().calls()).as("Extra Markets off").isEmpty();
    }

    @Test
    void favouritesGamesNotMatchedYetAreListedUpToTheirPriceSoTheFirstRefreshFetchesThem() {
        // Arsenal v Spurs in 10 days, not matched to The Odds API yet (its match result hasn't been fetched); Fulham v
        // Chelsea (no favourite) and Arsenal's Championship game (no odds there) aren't listed
        Db.update(store, "INSERT INTO teams (id, name) VALUES (5, 'Ipswich')");
        Db.update(store, "INSERT INTO games (id, competition, kickoff_at, home_team_id, away_team_id, status) VALUES "
                + "(3, 'PL', ?, 1, 3, 'SCHEDULED'), (4, 'PL', ?, 4, 2, 'SCHEDULED'), (5, 'ELC', ?, 5, 1, 'SCHEDULED')",
                at(10).toString(), at(11).toString(), at(12).toString());
        Calls.Breakdown a = plan.extraMarketsCalls().breakdown(wired.steward());
        assertThat(a.calls()).extracting(Calls.Line::label).hasSize(2)
                .anyMatch(l -> l.startsWith("Arsenal v Spurs · "));
        assertThat(a.calls()).filteredOn(i -> i.label().startsWith("Arsenal v Spurs")).singleElement()
                .satisfies(i -> {
                    assertThat(i.cost()).as("its 2 markets").isEqualTo(2);
                    assertThat(i.group()).isEqualTo("Premier League");
                    assertThat(i.due()).isTrue();
                });
        assertThat(a.amount()).isEqualTo(4);
        assertThat(a.cost()).as("up to: The Odds API may not list it").isEqualTo("up to 4 credits");
        assertThat(api.total()).as("no calls").isZero();
    }

    @Test
    void aBetWindowIsOneEssentialCallWithTheMatchResultTheTickedMarketsAndTheMainLine() {
        Calls.Breakdown a = plan.betWindowCalls().breakdown(wired.steward());
        assertThat(a.action()).isEqualTo("bet-window");
        assertThat(a.priority()).isEqualTo(Priority.ESSENTIAL);
        assertThat(a.calls()).as("one per bet window picked: HT, 60, 80").hasSize(3).allSatisfy(i -> {
            assertThat(i.label()).isEqualTo("Home / Draw / Away, Both Teams to Score, Over/Under Goals (all lines), Main goals line");
            assertThat(i.cost()).isEqualTo(4);
        });
        assertThat(a.amount()).as("a whole match").isEqualTo(12);
        settings.setLiveOdds(false);
        assertThat(plan.betWindowCalls().calls()).as("Live Odds off").isEmpty();
    }

    @Test
    void withExtraMarketsOffABetWindowIsTheMatchResultOnly() {
        settings.setRefreshOptions(true, "off", List.of("btts", "alternate_totals"));
        assertThat(plan.betWindowCalls().calls()).extracting(Calls.Entry::label).containsOnly("Home / Draw / Away");
    }

    @Test
    void withTheBookmakerOffNothingIsListed() {
        settings.setOddsOn(false);
        assertThat(plan.matchResultCalls().calls()).isEmpty();
        assertThat(plan.extraMarketsCalls().calls()).isEmpty();
        assertThat(plan.betWindowCalls().calls()).isEmpty();
    }

    @Test
    void whatFitsKeepsTheSoonestMatchesAndThePageSendsNoIds() {
        favourites.replaceAll(List.of(new FavouritesRepository.NewFavourite(1L, "Arsenal", "club"),
                new FavouritesRepository.NewFavourite(3L, "Spurs", "club")));
        wired.odds().save("soccer_epl", now.toString(), 30, "h2h,totals", "skybet", 2, TheOddsApiOdds.matches("["
                + "{\"id\":\"e1\",\"commence_time\":\"" + at(3) + "\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[]},"
                + "{\"id\":\"e2\",\"commence_time\":\"" + at(4) + "\",\"home_team\":\"Spurs\",\"away_team\":\"Fulham\",\"bookmakers\":[]}]", "soccer_epl"));
        assertThat(plan.extraMatches()).extracting(OddsPlan.Match::event).containsExactly("e1", "e2");
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{\"id\":\"e1\",\"bookmakers\":[]}", Map.of("x-requests-last", "2"));
        api.answer("/sports/soccer_epl/events/e2/odds", 200, "{\"id\":\"e2\",\"bookmakers\":[]}", Map.of("x-requests-last", "2"));

        plan.refresh(false, 3);                                       // 2 credits a match: only the soonest fits

        assertThat(api.count("/sports/soccer_epl/events/e1/odds")).as("the soonest").isEqualTo(1);
        assertThat(api.count("/sports/soccer_epl/events/e2/odds")).as("What Fits: left out").isZero();
        assertThat(api.last().query()).contains("markets=btts,alternate_totals").contains("bookmakers=skybet");
    }

    @Test
    void refreshOddsAnswersWhatItSpent() {
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        String body = io.github.freid001.sportsbettingassistant.json.JsonMaps.write(
                new io.github.freid001.sportsbettingassistant.controller.RefreshOddsController(plan, wired.odds()).refreshOdds(true, null));
        assertThat(body).contains("\"results\":[").contains("\"usage\":{\"spent\":0");
    }
}
