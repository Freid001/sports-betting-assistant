package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.clockworkcastle.steward.Allowance;
import io.github.clockworkcastle.steward.Breakdown;
import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.config.BettingActions;
import io.github.freid001.sportsbettingassistant.repository.FavouritesRepository;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;

/** The Odds API rows' breakdowns in Settings (call-breakdown): from Settings and what's saved, no calls. */
class OddsBreakdownsTest {

    static final Allowance ODDS = new Allowance() {
        public String resource() { return OddsApiAllowance.NAME; }
        public String unit() { return "credits"; }
        public long limit() { return 500; }
        public Period period() { return Period.MONTH; }
    };

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    SettingsService settings;
    FavouritesRepository favourites;
    OddsBreakdowns breakdowns;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        settings = SettingsService.on(store);
        favourites = new FavouritesRepository(JdbcClient.create(store.dataSource()));
        OddsCacheService odds = new OddsCacheService(new TheOddsApiOdds(new OddsApiClient("k", api.url())), store,
                new MockEnvironment().withProperty("football.tournaments[0]", "epl").withProperty("football.tournaments[1]", "uefa_champs_league")
                        .withProperty("odds-api.bookmakers.skybet", "btts,alternate_totals"));
        odds.setSettings(settings);
        breakdowns = new OddsBreakdowns(odds, settings, new FootballRepository(store), favourites);
        // Arsenal (a favourite) v Chelsea in 3 days, Spurs v Fulham in 4: Premier League games; none in the Champions League
        Instant soon = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Db.update(store, "INSERT INTO teams (id, name) VALUES (1, 'Arsenal'), (2, 'Chelsea'), (3, 'Spurs'), (4, 'Fulham')");
        Db.update(store, "INSERT INTO games (competition, kickoff_at, home_team_id, away_team_id, status) VALUES ('PL', ?, 1, 2, 'SCHEDULED'), ('PL', ?, 3, 4, 'SCHEDULED')",
                soon.plus(Duration.ofDays(3)).toString(), soon.plus(Duration.ofDays(4)).toString());
        favourites.replaceAll(List.of(new FavouritesRepository.NewFavourite(1L, "Arsenal", "club")));
        settings.setRefreshOptions(true, "favs", List.of("btts", "alternate_totals", "correct_score"));   // correct score: not Sky Bet's
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void matchResultIsTwoCreditsPerCompetitionAndOneOutOfSeasonCostsNothing() {
        assertThat(breakdowns.matchResult()).extracting(c -> c.label() + (c.due() ? "" : " (" + c.notDueBecause() + ")"))
                .containsExactly("Premier League · Home / Draw / Away", "Premier League · Main goals line",
                        "UEFA Champions League · Home / Draw / Away (no games in the next 30 days)",
                        "UEFA Champions League · Main goals line (no games in the next 30 days)");
    }

    @Test
    void extraMarketsAreEachTickedMarketTheBookmakerOffersForEachFavouritesMatch() {
        assertThat(breakdowns.extraMarkets()).extracting(c -> c.group().replaceFirst(" · .*", "") + ": " + c.label())
                .containsExactly("Arsenal v Chelsea: Both Teams to Score", "Arsenal v Chelsea: Over/Under Goals (all lines)");
        settings.setRefreshOptions(true, "off", List.of("btts"));
        assertThat(breakdowns.extraMarkets()).as("Extra Markets off").isEmpty();
    }

    @Test
    void aBetWindowIsEssentialAndFetchesTheMatchResultTheTickedMarketsAndTheMainLine() {
        Breakdown.Answer a = Breakdown.of(BettingActions.BET_WINDOW, breakdowns::betWindow).answer(
                new Steward(List.of(ODDS), new MemoryAllowanceStore()));
        assertThat(a.priority()).isEqualTo(Priority.ESSENTIAL);
        assertThat(a.calls()).extracting(Breakdown.Item::label)
                .containsExactly("Home / Draw / Away", "Both Teams to Score", "Over/Under Goals (all lines)", "Main goals line");
        assertThat(a.cost()).isEqualTo("4 credits");
        assertThat(api.total()).as("no calls").isZero();
    }

    @Test
    void withTheBookmakerOffNothingIsFetched() {
        settings.setOddsOn(false);
        assertThat(breakdowns.matchResult()).isEmpty();
        assertThat(breakdowns.extraMarkets()).isEmpty();
        assertThat(breakdowns.betWindow()).isEmpty();
    }
}
