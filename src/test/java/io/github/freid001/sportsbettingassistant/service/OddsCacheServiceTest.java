package io.github.freid001.sportsbettingassistant.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

import io.github.clockworkcastle.steward.MemoryAllowanceStore;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.support.OddsCache;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.support.FakeServer;
import io.github.freid001.sportsbettingassistant.support.TempStore;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiClient;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.TheOddsApiOdds;
import io.github.freid001.sportsbettingassistant.support.Db;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsRefused;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import static io.github.freid001.sportsbettingassistant.support.JsonOf.json;

/** Saving odds to files, reading them back, and refreshing only tournaments that have fixtures. */
class OddsCacheServiceTest {

    private static final String SPORTS = "[{\"key\":\"soccer_epl\"},{\"key\":\"soccer_uefa_champs_league\"}]";
    // (kick-offs in the future: a saved match that has kicked off is kept, not a fixture still to come)
    private static final String EVENTS = "[{\"id\":\"e1\",\"commence_time\":\"2030-11-21T15:00:00Z\"},"
            + "{\"id\":\"e2\",\"commence_time\":\"2030-11-21T17:30:00Z\"}]";

    @TempDir
    Path tmp;
    FakeServer api;
    Store store;
    OddsCacheService cache;

    @BeforeEach
    void setUp() {
        api = new FakeServer();
        store = TempStore.in(tmp);
        MockEnvironment env = new MockEnvironment()
                .withProperty("football.tournaments[0]", "epl")
                .withProperty("football.tournaments[1]", " uefa_champs_league ")
                .withProperty("football.tournaments[2]", "fifa_world_cup");
        cache = OddsCache.of(api, store, env);
    }

    /** The Odds API's events (its JSON) as our matches, as its adapter reads them. */
    private static List<Match> matches(String theOddsApiJson) {
        return TheOddsApiOdds.matches(theOddsApiJson, "soccer_epl");
    }

    /** A sport's saved odds as the pages get them (JSON). */
    private String saved(String sport) {
        return json(cache.read(sport).orElseThrow());
    }

    @AfterEach
    void stop() {
        api.close();
        store.close();
    }

    @Test
    void tournamentsComeFromConfigAsApiKeys() {
        assertThat(cache.tournaments()).containsExactly("soccer_epl", "soccer_uefa_champs_league", "soccer_fifa_world_cup");
    }

    @Test
    void refreshSavesTheOddsWithWhenAndWhatWasFetched() throws Exception {
        api.answer("/sports/soccer_epl/odds", 200, EVENTS, Map.of("x-requests-last", "2"));

        SavedOdds res = cache.refresh("soccer_epl", "h2h, totals", "skybet", 30);

        String saved = saved("soccer_epl");
        assertThat(saved).startsWith("{\"sport\":\"soccer_epl\"").contains("\"markets\":\"h2h,totals\"")
                .contains("\"creditsUsed\":\"2\"").contains("\"id\":\"e1\"").contains("\"id\":\"e2\"");
        assertThat(json(res)).isEqualTo(saved);
        assertThat(api.last().query()).contains("markets=h2h,totals").contains("bookmakers=skybet")
                .contains("oddsFormat=decimal").contains("commenceTimeFrom=").contains("commenceTimeTo=");
        assertThat(cache.cachedSports()).containsExactly("soccer_epl");
        assertThat(cache.hasFixtures("soccer_epl")).isTrue();
    }

    @Test
    void aFailedRefreshKeepsTheOldFile() {
        api.answer("/sports/soccer_epl/odds", 429, "{\"message\":\"quota\"}");
        assertThatThrownBy(() -> cache.refresh("soccer_epl", "h2h", "skybet", 30)).isInstanceOf(OddsRefused.class)
                .hasMessageContaining("429").hasMessageContaining("quota");
        assertThat(cache.read("soccer_epl")).isEmpty();
        assertThat(cache.cachedSports()).isEmpty();
    }

    @Test
    void otherSportsAreSavedSeparately() {
        api.answer("/sports/tennis_atp/odds", 200, "[]");
        cache.refresh("tennis_atp", "h2h", "skybet", 7);
        assertThat(cache.read("tennis_atp")).isPresent();
        assertThat(cache.hasFixtures("tennis_atp")).isFalse();
        assertThat(cache.cachedSports()).isEmpty();
    }

    @Test
    void refreshChecksItsInputs() {
        assertThatThrownBy(() -> cache.refresh("../x", "h2h", "skybet", 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refresh("soccer_epl", "h2h;drop", "skybet", 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refresh("soccer_epl", "", "skybet", 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refresh("soccer_epl", "h2h", "skybet", 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refresh("soccer_epl", "h2h", "skybet", 61)).isInstanceOf(IllegalArgumentException.class);
        assertThat(api.requests).isEmpty();
    }

    @Test
    void refreshAllSkipsTournamentsWithoutFixturesForFree() {
        api.answer("/sports", 200, SPORTS);
        api.answer("/sports/soccer_epl/odds", 200, EVENTS, Map.of("x-requests-last", "2"));
        api.answer("/sports/soccer_uefa_champs_league/odds", 500, "{}");

        List<OddsAnswers.Refreshed> summary = cache.refreshAll("h2h,totals", "skybet", 30);

        assertThat(summary).containsExactly(new OddsAnswers.Refreshed("soccer_epl", "refreshed", 2, 2),
                new OddsAnswers.Refreshed("soccer_uefa_champs_league", "error 500", null, 0),
                new OddsAnswers.Refreshed("soccer_fifa_world_cup", "inactive", null, 0));
        assertThat(api.count("/sports/soccer_fifa_world_cup/odds")).isZero();
    }

    @Test
    void theMatchesComingUpAreListedForFreeWithoutOddsThenRefreshOddsFillsThemIn() throws Exception {
        api.answer("/sports", 200, SPORTS);
        api.answer("/sports/soccer_epl/events", 200, "[{\"id\":\"e1\",\"sport_title\":\"EPL\",\"commence_time\":\"2030-01-01T15:00:00Z\","
                + "\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\"},{\"id\":\"e2\",\"sport_title\":\"EPL\","
                + "\"commence_time\":\"2030-01-01T17:30:00Z\",\"home_team\":\"Spurs\",\"away_team\":\"Leeds\"}]");

        var listed = cache.listMatches(30, false);
        assertThat(listed).extracting(OddsAnswers.Listed::status).contains("listed", "inactive");
        assertThat(api.count("/sports/soccer_epl/odds")).isZero();                     // no odds asked for: no credits
        assertThat(cache.cachedSports()).contains("soccer_epl");
        String raw = saved("soccer_epl");
        assertThat(raw).contains("\"fetchedAt\":null");                              // no odds yet
        var read = JsonMaps.parse(raw);
        assertThat(JsonMaps.maps(read.get("events"))).extracting(e -> e.get("homeName")).containsExactly("Arsenal", "Spurs");

        assertThat(cache.listMatches(30, false)).extracting(OddsAnswers.Listed::sport)   // again within 30 minutes: not asked
                .doesNotContain("soccer_epl");                                        // (a sport not listed yet is tried again)
        assertThat(api.count("/sports/soccer_epl/events")).isEqualTo(1);

        api.answer("/sports/soccer_epl/events", 200, "[{\"id\":\"e1\",\"sport_title\":\"EPL\",\"commence_time\":\"2030-01-01T15:00:00Z\","
                + "\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\"}]");
        cache.listMatches(30, true);                                                  // e2 postponed: gone (it had no odds)
        assertThat(cache.eventCount("soccer_epl")).isEqualTo(1);
    }

    @Test
    void withTheBookmakerOffNoOddsAreAskedForButTheFreeMatchListStillWorks() {
        var settings = SettingsService.on(store);
        cache.setSettings(settings);
        settings.setOddsOn(false);
        api.answer("/sports", 200, SPORTS);
        api.answer("/sports/soccer_epl/events", 200, "[]");

        assertThatThrownBy(() -> cache.refresh("soccer_epl", "h2h", "skybet", 30)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Odds are off");
        assertThatThrownBy(() -> cache.refreshAll("h2h", "skybet", 30)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> cache.refreshLive("soccer_epl", "e1", "skybet", "HT")).isInstanceOf(IllegalStateException.class);
        assertThat(api.count("/sports/soccer_epl/odds")).isZero();
        assertThat(api.count("/sports/soccer_epl/events/e1/odds")).isZero();
        assertThat(cache.listMatches(30, true)).isNotEmpty();                         // free: still listed

        settings.setOddsOn(true);
        api.answer("/sports/soccer_epl/odds", 200, EVENTS, Map.of("x-requests-last", "1"));
        assertThat(cache.refresh("soccer_epl", "h2h", "skybet", 30).events()).hasSize(2);
    }

    @Test
    void refreshAllStopsIfTheSportsListFails() {
        api.answer("/sports", 401, "{\"message\":\"bad key\"}");
        assertThatThrownBy(() -> cache.refreshAll("h2h", "skybet", 30)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("bad key");
    }

    @Test
    void quotaUsesTheFreeSportsCall() {
        api.answer("/sports", 200, SPORTS, Map.of("x-requests-remaining", "480"));
        assertThat(cache.quota().remaining()).isEqualTo(480L);
        assertThat(api.last().path()).isEqualTo("/sports");
    }

    @Test
    void creditsDefaultToZeroWhenTheApiDoesNotSay() {
        api.answer("/sports", 200, "[{\"key\":\"soccer_epl\"}]");
        api.answer("/sports/soccer_epl/odds", 200, "[]");
        assertThat(cache.refreshAll("h2h", "skybet", 30)).contains(new OddsAnswers.Refreshed("soccer_epl", "refreshed", 0, 0));
    }

    @Test
    void otherSportsCanBeReadBack() {
        api.answer("/sports/tennis_atp/odds", 200, "[]");
        cache.refresh("tennis_atp", "h2h", "skybet", 7);
        assertThat(cache.read("tennis_atp")).isPresent();
        assertThatThrownBy(() -> cache.refresh("soccer_epl", null, "skybet", 30)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void everyPriceComesBackInTheSameShapeAndOrder() {
        String events = "[{\"id\":\"e1\",\"sport_key\":\"soccer_epl\",\"sport_title\":\"EPL\",\"commence_time\":\"2030-11-21T15:00:00Z\","
                + "\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[{\"key\":\"skybet\",\"title\":\"Sky Bet\","
                + "\"markets\":[{\"key\":\"h2h\",\"last_update\":\"t1\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8},"
                + "{\"name\":\"Chelsea\",\"price\":4.5},{\"name\":\"Draw\",\"price\":3.6}]},"
                + "{\"key\":\"totals\",\"last_update\":\"t2\",\"outcomes\":[{\"name\":\"Over\",\"price\":1.9,\"point\":2.5},"
                + "{\"name\":\"Under\",\"price\":1.95,\"point\":2.5}]},"
                + "{\"key\":\"player_shots_on_target\",\"last_update\":\"t3\",\"outcomes\":[{\"name\":\"Over\","
                + "\"description\":\"Bukayo Saka\",\"price\":2.1,\"point\":1}]}]}]}]";
        cache.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h,totals", "skybet", 3, matches(events));

        String json = saved("soccer_epl");
        assertThat(json).contains("\"fetchedAt\":\"2026-11-19T12:00:00Z\"").contains("\"days\":30")
                .contains("\"bookmakers\":[{\"key\":\"skybet\",\"title\":\"Sky Bet\",\"markets\":[{\"key\":\"h2h\",\"updatedAt\":\"t1\","
                        + "\"prices\":[{\"name\":\"Arsenal\",\"price\":1.8},{\"name\":\"Chelsea\",\"price\":4.5},{\"name\":\"Draw\",\"price\":3.6}]}")
                .contains("{\"name\":\"Over\",\"point\":2.5,\"price\":1.9}")
                .contains("{\"name\":\"Over\",\"description\":\"Bukayo Saka\",\"point\":1.0,\"price\":2.1}")
                .contains("\"homeName\":\"Arsenal\"").contains("\"kickoffAt\":\"2030-11-21T15:00:00Z\"")
                .doesNotContain("outcomes").doesNotContain("commence_time").doesNotContain("home_team\"");

        cache.save("soccer_epl", "2026-11-20T12:00:00Z", 30, "h2h", "skybet", 1, matches("[]"));   // an empty refresh: saved,
        assertThat(saved("soccer_epl")).contains("\"fetchedAt\":\"2026-11-20T12:00:00Z\"").contains("\"homeName\":\"Arsenal\"");
        assertThat(cache.hasFixtures("soccer_epl")).as("the match not started is kept").isTrue();
    }


    // ---------------------------------------------------------------- all markets, one request per match

    private static String soon(int hours) {
        return Instant.now().plus(Duration.ofHours(hours)).truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /** Two upcoming matches saved by Refresh Odds, with their match result. */
    private void twoMatchesSaved() {
        cache.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h,totals", "skybet", 2, matches("["
                + "{\"id\":\"e1\",\"commence_time\":\"" + soon(48) + "\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\","
                + "\"bookmakers\":[{\"key\":\"skybet\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8}]}]}]},"
                + "{\"id\":\"e2\",\"commence_time\":\"" + soon(72) + "\",\"home_team\":\"Spurs\",\"away_team\":\"Ipswich\","
                + "\"bookmakers\":[]}]"));
    }

    private static final String E1_MARKETS = "{\"id\":\"e1\",\"bookmakers\":[{\"key\":\"skybet\",\"title\":\"Sky Bet\",\"markets\":["
            + "{\"key\":\"btts\",\"outcomes\":[{\"name\":\"Yes\",\"price\":1.7},{\"name\":\"No\",\"price\":2.1}]},"
            + "{\"key\":\"alternate_totals\",\"outcomes\":[{\"name\":\"Over\",\"price\":1.9,\"point\":2.5},{\"name\":\"Under\",\"price\":1.9,\"point\":2.5}]}]}]}";

    @Test
    void allMarketsAreFetchedPerMatchSavedAndSummed() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, E1_MARKETS, Map.of("x-requests-last", "2", "x-requests-remaining", "478"));
        api.answer("/sports/soccer_epl/events/e2/odds", 200, "{\"id\":\"e2\",\"bookmakers\":[]}", Map.of("x-requests-last", "0"));

        OddsAnswers.Extras summary = cache.refreshExtras("soccer_epl", 30, "skybet");

        assertThat(summary.matches()).isEqualTo(2);
        assertThat(summary.credits()).isEqualTo(2);
        assertThat(summary.errors()).isZero();
        assertThat(summary.markets()).isEqualTo(Map.of("alternate_totals", 1, "btts", 1));
        assertThat(api.last().query()).contains("markets=" + String.join(",", cache.extraMarkets("skybet"))).contains("bookmakers=skybet");
        String json = saved("soccer_epl");
        // Match result first, then the extra markets; and when "all markets" were fetched
        assertThat(json.indexOf("\"key\":\"h2h\"")).isLessThan(json.indexOf("\"key\":\"btts\""));
        assertThat(json).contains("{\"name\":\"Over\",\"point\":2.5,\"price\":1.9}").contains("\"extrasFetchedAt\":{\"skybet\":\"20");
        assertThat(Db.query(store, "SELECT market FROM odds_extra_fetch_markets WHERE event_id = 'e1' AND bookmaker = 'skybet' "
                + "ORDER BY market", rs -> rs.getString(1))).containsExactly("alternate_totals", "btts");   // what came back
    }

    @Test
    void aNormalRefreshOddsKeepsTheExtraMarketsButDropsAMatchCalledOffBeforeKickOff() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, E1_MARKETS);
        api.answer("/sports/soccer_epl/events/e2/odds", 200, "{}");
        cache.refreshExtras("soccer_epl", 30, "skybet");

        // Refresh Odds again: e1 has a new match-result price, e2 (kicking off in 3 days) is no longer listed: called off
        cache.save("soccer_epl", "2026-11-20T12:00:00Z", 30, "h2h,totals", "skybet", 2, matches("[{\"id\":\"e1\",\"commence_time\":\""
                + soon(24) + "\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[{\"key\":\"skybet\",\"markets\":["
                + "{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":2.0}]}]}]}]"));

        String json = saved("soccer_epl");
        assertThat(json).contains("\"price\":2.0").doesNotContain("\"price\":1.8")   // match result replaced
                .contains("\"key\":\"btts\"")                                          // extra markets kept
                .doesNotContain("\"id\":\"e2\"");                                       // called-off match gone
        assertThat(Db.first(store, "SELECT COUNT(*) FROM odds_extra_fetches WHERE event_id = 'e2'", rs -> rs.getInt(1))).contains(0);
    }

    @Test
    void aMatchThatHasKickedOffKeepsItsPreMatchOddsWhenTheNextRefreshNoLongerListsIt() {
        // Arsenal v Chelsea kicked off an hour ago with Sky Bet's 1.8 saved; a later Refresh Odds (or the free list)
        // no longer lists it, as the API drops a game once it starts: its pre-match odds stay, for the match page after
        cache.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h", "skybet", 1, matches("[{\"id\":\"e1\",\"commence_time\":\""
                + soon(-1) + "\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[{\"key\":\"skybet\",\"markets\":["
                + "{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8}]}]}]}]"));
        cache.save("soccer_epl", "2026-11-20T12:00:00Z", 30, "h2h", "skybet", 1, matches("[]"));
        api.answer("/sports", 200, SPORTS);
        api.answer("/sports/soccer_epl/events", 200, "[]");
        cache.listMatches(30, true);
        assertThat(Db.first(store, "SELECT COUNT(*) FROM odds_events WHERE id = 'e1'", rs -> rs.getInt(1))).contains(1);
        assertThat(Db.query(store, "SELECT price FROM odds_prices WHERE event_id = 'e1'", rs -> rs.getDouble(1))).containsExactly(1.8);
    }

    @Test
    void allMarketsUsesTheLastCreditsThenStops() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "2"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, E1_MARKETS, Map.of("x-requests-last", "2", "x-requests-remaining", "0"));
        OddsAnswers.Extras summary = cache.refreshExtras("soccer_epl", 30, "skybet");
        assertThat(summary.matches()).isEqualTo(1);
        assertThat(summary.credits()).isEqualTo(2);   // the last 2 credits are used
        assertThat(summary.stopped()).contains("no credits left");
        assertThat(api.count("/sports/soccer_epl/events/e2/odds")).isZero();            // then it stops
    }

    @Test
    void allMarketsReportsFailedMatchesAndStopsOnARateLimit() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 422, "{\"message\":\"Invalid market\"}");
        api.answer("/sports/soccer_epl/events/e2/odds", 429, "{\"message\":\"slow down\"}");
        OddsAnswers.Extras summary = cache.refreshExtras("soccer_epl", 30, "skybet");
        assertThat(summary.errors()).isEqualTo(1);
        assertThat(summary.lastError()).isEqualTo("HTTP 422: Invalid market");
        assertThat(summary.stopped()).contains("429");
    }

    @Test
    void allMarketsOnlyAsksForMatchesWithinTheDaysGivenAndChecksItsInput() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{}");
        assertThat(cache.refreshExtras("soccer_epl", 2, "skybet").matches()).isEqualTo(1);   // e2 is 3 days away
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 0, "skybet")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 7, "sky;bet")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void extraMarketsComeFromTheSettingsPerBookmaker() {
        OddsCacheService custom = OddsCache.of(api, store, new MockEnvironment().withProperty("odds-api.bookmakers.betway", " btts, alternate_totals_corners "));
        assertThat(custom.extraMarkets()).containsOnlyKeys("betway");
        assertThat(custom.extraMarkets("betway")).containsExactly("btts", "alternate_totals_corners");
        assertThatThrownBy(() -> custom.extraMarkets("skybet")).hasMessageContaining("betway");
        // Without settings: Sky Bet and what it offers through The Odds API
        assertThat(cache.extraMarkets()).containsOnlyKeys("skybet");
        assertThat(cache.extraMarkets("skybet")).contains("btts", "alternate_totals").doesNotContain("alternate_totals_corners");
    }

    @Test
    void marketsTheBookmakerDoesntOfferAreRefused() {
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 7, "skybet", List.of("alternate_totals_corners")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 7, "betfred_uk")).hasMessageContaining("skybet");
    }

    @Test
    void eachBookmakersPricesAreKeptSeparately() {
        OddsCacheService two = OddsCache.of(api, store, new MockEnvironment()
                .withProperty("odds-api.bookmakers.skybet", "btts").withProperty("odds-api.bookmakers.betway", "btts,alternate_totals_corners"));
        String match = "{\"id\":\"e1\",\"commence_time\":\"" + soon(48) + "\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\",\"bookmakers\":[";
        two.save("soccer_epl", "2026-11-19T12:00:00Z", 30, "h2h", "skybet", 1, matches("[" + match
                + "{\"key\":\"skybet\",\"title\":\"Sky Bet\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.8}]}]}]}]"));
        two.save("soccer_epl", "2026-11-19T12:05:00Z", 30, "h2h", "betway", 1, matches("[" + match
                + "{\"key\":\"betway\",\"title\":\"Betway\",\"markets\":[{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Arsenal\",\"price\":1.85}]}]}]}]"));
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{\"bookmakers\":[{\"key\":\"betway\",\"title\":\"Betway\",\"markets\":["
                + "{\"key\":\"alternate_totals_corners\",\"outcomes\":[{\"name\":\"Over\",\"price\":1.9,\"point\":9.5}]}]}]}");
        assertThat(two.refreshExtras("soccer_epl", 30, "betway", List.of("alternate_totals_corners"))).extracting(OddsAnswers.Extras::bookmaker).isEqualTo("betway");
        assertThat(api.last().query()).contains("bookmakers=betway");

        String json = json(two.read("soccer_epl").orElseThrow());
        assertThat(json).contains("\"key\":\"skybet\"").contains("\"price\":1.8}")    // Betway's refresh kept Sky Bet's price
                .contains("\"key\":\"betway\"").contains("\"price\":1.85").contains("\"point\":9.5")
                .contains("\"extrasFetchedAt\":{\"betway\":\"20");
    }

    @Test
    void onlyTheTickedMarketsAreFetchedAndReplaced() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e1/odds", 200, E1_MARKETS);
        api.answer("/sports/soccer_epl/events/e2/odds", 200, "{}");
        cache.refreshExtras("soccer_epl", 30, "skybet");   // BTTS and goals lines saved

        // Now only BTTS is ticked, with a new price: goals lines from before are kept
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{\"bookmakers\":[{\"key\":\"skybet\",\"markets\":["
                + "{\"key\":\"btts\",\"outcomes\":[{\"name\":\"Yes\",\"price\":1.5}]}]}]}");
        OddsAnswers.Extras summary = cache.refreshExtras("soccer_epl", 30, "skybet", List.of("btts"));

        assertThat(api.last().query()).contains("markets=btts&");
        assertThat(summary.markets()).isEqualTo(Map.of("btts", 1));
        String json = saved("soccer_epl");
        assertThat(json).contains("\"price\":1.5").doesNotContain("\"price\":1.7").contains("\"key\":\"alternate_totals\"");
    }

    @Test
    void tickedMarketsMustBeExtraMarkets() {
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 7, "skybet", List.of("h2h_lay")))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("btts");
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 7, "skybet", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void extraMarketsCanBeLimitedToSomeMatches() {
        twoMatchesSaved();
        api.answer("/sports", 200, "[]", Map.of("x-requests-remaining", "480"));
        api.answer("/sports/soccer_epl/events/e2/odds", 200, "{}");
        OddsAnswers.Extras summary = cache.refreshExtras("soccer_epl", 30, "skybet", List.of("btts"), Set.of("e2", "elsewhere"));
        assertThat(summary.matches()).isEqualTo(1);
        assertThat(api.count("/sports/soccer_epl/events/e1/odds")).isZero();
        assertThat(cache.refreshExtras("soccer_epl", 30, "skybet", List.of("btts"), Set.of()).matches()).isZero();
        assertThatThrownBy(() -> cache.refreshExtras("soccer_epl", 30, "skybet", List.of("btts"), Set.of("../x")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void availableMarketsListsEachBookmakersMarkets() {
        api.answer("/sports/soccer_epl/events/e1/markets", 200, "{\"id\":\"e1\",\"home_team\":\"Arsenal\",\"away_team\":\"Chelsea\","
                + "\"bookmakers\":[{\"key\":\"skybet\",\"markets\":[{\"key\":\"h2h\"}]},"
                + "{\"key\":\"betfred_uk\",\"markets\":[{\"key\":\"totals\"},{\"key\":\"btts\"},{\"key\":\"h2h\"}]}]}",
                Map.of("x-requests-last", "1"));
        OddsAnswers.MarketsOffered out = cache.availableMarkets("soccer_epl", "e1", "uk");
        assertThat(out.home()).isEqualTo("Arsenal");
        assertThat(out.credits()).isEqualTo(1);
        assertThat(out.bookmakers()).isEqualTo(Map.of("skybet", List.of("h2h"),
                "betfred_uk", List.of("btts", "h2h", "totals")));
        assertThat(api.last().query()).isEqualTo("regions=uk");                 // the key goes in a header, not here
        assertThat(api.last().header("x-api-key")).isNotBlank();
        api.answer("/sports/soccer_epl/events/gone/markets", 404, "{\"message\":\"Event not found\"}");
        assertThatThrownBy(() -> cache.availableMarkets("soccer_epl", "gone", "uk")).hasMessageContaining("404: Event not found");
    }

    // ---------------------------------------------------------------- in-play prices

    private static final String LIVE = "{\"id\":\"e1\",\"bookmakers\":[{\"key\":\"skybet\",\"markets\":["
            + "{\"key\":\"h2h\",\"outcomes\":[{\"name\":\"Tottenham Hotspur\",\"price\":1.36},{\"name\":\"Draw\",\"price\":4.5},{\"name\":\"Ipswich Town\",\"price\":11}]},"
            + "{\"key\":\"alternate_totals\",\"outcomes\":[{\"name\":\"Over\",\"price\":1.5,\"point\":1.5}]}]}]}";

    @Test
    void aBetWindowsPricesMaySpendTheCreditsKeptSpareButOtherOddsWorkMayNot() {
        var clients = new StaticListableBeanFactory().getBeanProvider(OddsApiClient.class);
        Steward steward = new Steward(List.of(new OddsApiAllowance(clients)), new MemoryAllowanceStore());
        OddsCacheService guarded = OddsCache.of(api, store, new MockEnvironment().withProperty("football.tournaments[0]", "epl"), steward);
        steward.hooks().said(OddsApiAllowance.NAME, 10L, 500L, null);        // 10 left: below the 20 kept for bet windows
        api.answer("/sports/soccer_epl/events/e1/odds", 200, LIVE, Map.of("x-requests-last", "3"));

        assertThat(guarded.refreshLive("soccer_epl", "e1", "skybet", "HT").credits()).isEqualTo(3);   // essential
        assertThatThrownBy(() -> guarded.testLive("soccer_epl", "e1", "skybet", List.of("h2h")))
                .hasMessageContaining("kept spare");                                                  // normal
    }

    @Test
    void livePricesAreFetchedForTheResultAndTheBookmakersGoalsMarketsAndKeptApartByPoint() {
        api.answer("/sports/soccer_epl/events/e1/odds", 200, LIVE, Map.of("x-requests-last", "3"));

        OddsAnswers.Live live = cache.refreshLive("soccer_epl", "e1", "skybet", "HT");

        assertThat(api.last().query()).contains("markets=h2h,alternate_totals,btts").contains("bookmakers=skybet");
        assertThat(live.credits()).isEqualTo(3);
        assertThat(live.eventId()).isEqualTo("e1");
        assertThat(String.valueOf(live.markets())).contains("Ipswich Town").contains("point=1.5");
        assertThat(live.point()).isEqualTo("HT");
        cache.refreshLive("soccer_epl", "e1", "skybet", "60");
        var points = cache.live("e1", "skybet").points();
        assertThat(points).containsOnlyKeys("HT", "60");
        assertThat(points.get("HT").fetchedAt()).isEqualTo(live.fetchedAt());
        assertThat(String.valueOf(points.get("HT").markets())).contains("Tottenham Hotspur").contains("1.36");
        assertThat(cache.live("e2", "skybet").points()).isEmpty();
        assertThat(Db.first(store, "SELECT COUNT(*) FROM odds_prices", rs -> rs.getInt(1)).orElse(0)).isZero();
    }

    @Test
    void anEmptyLiveAnswerKeepsTheOddsAlreadySavedForThatPoint() {
        api.answer("/sports/soccer_epl/events/e1/odds", 200, LIVE, Map.of("x-requests-last", "2"));
        cache.refreshLive("soccer_epl", "e1", "skybet", "80");
        api.answer("/sports/soccer_epl/events/e1/odds", 200, "{\"id\":\"e1\",\"bookmakers\":[]}", Map.of("x-requests-last", "0"));
        assertThatThrownBy(() -> cache.refreshLive("soccer_epl", "e1", "skybet", "80"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("no in-play odds");
        assertThat(String.valueOf(cache.live("e1", "skybet").points().get("80").markets())).contains("Tottenham Hotspur");
    }

    @Test
    void aRefusedLiveFetchSaysWhy() {
        api.answer("/sports/soccer_epl/events/e1/odds", 404, "{\"message\":\"Event not found\"}");
        assertThatThrownBy(() -> cache.refreshLive("soccer_epl", "e1", "skybet", "HT"))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("404").hasMessageContaining("Event not found");
        assertThatThrownBy(() -> cache.refreshLive("soccer_epl", "e1", "nobody", "HT")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> cache.refreshLive("soccer_epl", "e1", "skybet", "FT")).isInstanceOf(IllegalArgumentException.class);
    }

    /** Spurs and Ipswich as saved teams, so saved odds events are linked to their game. */
    private void spursAndIpswich() {
        Db.update(store, "INSERT INTO teams (id, name, short_name) VALUES (1, 'Tottenham Hotspur', 'Tottenham'), (2, 'Ipswich Town', 'Ipswich')");
        Db.update(store, "INSERT INTO competition_teams (competition, team_id) VALUES ('PL', 1), ('PL', 2)");
    }

    /** GOAL API's game g1 seen as the same game as odds event e1 (as Live Stats links it). */
    private void goalGameIsEventE1() {
        var games = new GameRepository(store);
        games.alsoKnownAs(games.game(GameRepository.ODDS, "e1").orElseThrow(),
                GameRepository.GOAL, "g1");
    }

    @Test
    void aFollowedGameWithNoSavedOddsIsFoundInTheFreeEventsListThenSavedSoItsNotLookedUpAgain() {
        spursAndIpswich();
        new GameRepository(store).link(GameRepository.GOAL, "g1", "PL", "2026-11-21T15:00:00Z", 1L, 2L);
        api.answer("/sports/soccer_epl/events", 200, "[{\"id\":\"e1\",\"commence_time\":\"2026-11-21T15:00:00Z\","
                + "\"home_team\":\"Tottenham Hotspur\",\"away_team\":\"Ipswich Town\"}]");
        assertThat(cache.findEvent("g1")).as("Refresh Odds never run").isEmpty();
        assertThat(cache.findOrListEvent("g1")).contains(new OddsAnswers.EventRef("soccer_epl", "e1"));
        assertThat(api.count("/sports/soccer_epl/events")).as("the free events list, once").isEqualTo(1);
        assertThat(java.net.URLDecoder.decode(api.last().query(), java.nio.charset.StandardCharsets.UTF_8)).contains("commenceTimeFrom=2026-11-21T13:00:00Z").contains("commenceTimeTo=2026-11-21T17:00:00Z");
        assertThat(cache.findOrListEvent("g1")).contains(new OddsAnswers.EventRef("soccer_epl", "e1"));
        assertThat(api.count("/sports/soccer_epl/events")).as("saved and linked: no second look-up").isEqualTo(1);
        assertThat(cache.findOrListEvent("not-a-game")).as("a game we don't know: nothing to look for").isEmpty();
        assertThat(api.total()).isEqualTo(1);
    }

    @Test
    void aSavedEventIsLinkedToItsGameAndAGoalApiGameFindsItById() {
        spursAndIpswich();
        cache.save("soccer_epl", "2026-11-20T12:00:00Z", 30, "h2h", "skybet", 1, matches("[{\"id\":\"e1\",\"commence_time\":"
                + "\"2026-11-21T15:00:00Z\",\"home_team\":\"Tottenham Hotspur\",\"away_team\":\"Ipswich Town\",\"bookmakers\":[]},"
                + "{\"id\":\"e2\",\"commence_time\":\"2026-11-21T15:00:00Z\",\"home_team\":\"Chelsea\",\"away_team\":\"Leeds\",\"bookmakers\":[]}]"));
        assertThat(cache.findEvent("g1")).isEmpty();                          // GOAL API's game not seen yet
        goalGameIsEventE1();
        assertThat(cache.findEvent("g1")).contains(new OddsAnswers.EventRef("soccer_epl", "e1"));
        assertThat(cache.findEvent("g2")).isEmpty();
        String saved = saved("soccer_epl");                // for the pages: the teams' ids
        assertThat(saved).contains("\"id\":\"e1\",\"oddsId\":null,\"gameId\":1,\"homeTeamId\":1,\"awayTeamId\":2")
                .contains("\"id\":\"e2\",\"oddsId\":null,\"gameId\":null");                    // Chelsea, Leeds: not saved teams
    }

    @Test
    void aSavedTimelinePointFetchesThatPointsOdds() {
        spursAndIpswich();
        cache.save("soccer_epl", "2026-11-20T12:00:00Z", 30, "h2h", "skybet", 1, matches("[{\"id\":\"e1\",\"commence_time\":"
                + "\"2026-11-21T15:00:00Z\",\"home_team\":\"Tottenham Hotspur\",\"away_team\":\"Ipswich Town\",\"bookmakers\":[]}]"));
        goalGameIsEventE1();
        api.answer("/sports/soccer_epl/events/e1/odds", 200, LIVE, Map.of("x-requests-last", "3", "x-requests-remaining", "400"));
        LiveOddsAtPoints atPoints = new LiveOddsAtPoints(cache);   // Sky Bet: nothing else picked
        var p = new LiveService.PointSaved("g1", "30", "2026-11-21T15:00:00Z", "Tottenham", "Ipswich");

        assertThat(atPoints.fetch(p)).isTrue();
        assertThat(cache.live("e1", "skybet").points()).containsOnlyKeys("30");

        var unknown = new LiveService.PointSaved("g2", "30", "2026-11-21T15:00:00Z", "Chelsea", "Leeds");
        assertThat(atPoints.fetch(unknown)).isFalse();   // not in the saved odds: no call
    }

    @Test
    void eachPointFetchesExactlyWhatIsTickedInSettings() {
        var settings = SettingsService.on(store);
        assertThat(new LiveOddsAtPoints(cache).marketsFor(null)).isNull();   // no Settings: the usual markets
        LiveOddsAtPoints atPoints = new LiveOddsAtPoints(cache, settings, Thread::startVirtualThread);
        var at60 = new LiveService.PointSaved("g1", "60", "k", "A", "B", "1-2");
        assertThat(atPoints.marketsFor(at60)).containsExactly("h2h");   // Home / Draw / Away ticked by default
        settings.setRefreshOptions(true, "favs", List.of("btts", "player_goal_scorer_anytime"));
        assertThat(atPoints.marketsFor(at60)).containsExactly("h2h", "btts", "player_goal_scorer_anytime");
        settings.setRefreshOptions(true, "all", List.of("alternate_totals"));   // all goal lines: the main one too
        assertThat(atPoints.marketsFor(at60)).containsExactly("h2h", "alternate_totals", "totals");
        assertThat(settings.refreshOptions().scope()).as("\"all\" (from before) is On: favourites").isEqualTo("favs");
        settings.setRefreshOptions(true, "off", List.of("btts"));
        assertThat(atPoints.marketsFor(at60)).as("Extra Markets Off: just the match result at the bet windows too").containsExactly("h2h");
        settings.setRefreshOptions(false, "off", List.of());
        assertThat(atPoints.marketsFor(at60)).as("the match result can't be turned off").containsExactly("h2h");
    }

    @Test
    void theBookmakerPickedInRefreshOddsIsKeptOnTheServerForTheWholeApp() {
        OddsCacheService two = OddsCache.of(api, store, new MockEnvironment()
                .withProperty("odds-api.bookmakers.skybet", "btts").withProperty("odds-api.bookmakers.betway", "btts"));
        assertThat(two.bookmaker()).isEqualTo("skybet");                   // nothing picked yet
        assertThat(two.setBookmaker("betway")).isEqualTo("betway");
        assertThat(two.bookmaker()).isEqualTo("betway");
        assertThatThrownBy(() -> two.setBookmaker("nobody")).isInstanceOf(IllegalArgumentException.class);
        assertThat(two.bookmaker()).isEqualTo("betway");
    }

    @Test
    void theCreditsLeftAreStewards() {   // odds spec, Quota: "Steward's count"
        Steward steward = OddsCache.steward();
        OddsCacheService counted = OddsCache.of(api, store, new MockEnvironment(), steward);
        steward.hooks().said(OddsApiAllowance.NAME, 300L, 500L, null);
        assertThat(counted.creditsLeft()).isEqualTo(300);
        assertThat(counted.usage(0).remaining()).isEqualTo(300L);
        assertThat(counted.usage(0).resetsAt()).isNotNull();          // the 1st of next month, from Steward
    }
}
