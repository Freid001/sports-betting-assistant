package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;

import org.springframework.stereotype.Component;


import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * GOAL API's paths and parameters for GoalEndpoints: each method one call through the guarded client, saving
 * nothing (GoalSavers do, with the fetch). In Spring Boot, Steward wraps this bean, so what's injected as GoalEndpoints
 * is checked, saved and logged.
 */
@Component
public class GoalCalls implements GoalEndpoints {

    private static final ZoneId UK = ZoneId.of("Europe/London");
    private final GoalApiClient api;
    private final FootballRepository tables;
    private final GoalStats stats;

    public GoalCalls(GoalApiClient api, FootballRepository tables, GoalStats stats) {
        this.api = api;
        this.tables = tables;
        this.stats = stats;
    }

    @Override
    public Map<String, Object> teams(String league) {
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/teams", Map.of("limit", String.valueOf(GoalStats.PAGE)));
    }

    @Override
    public Map<String, Object> fixtures(String league) {
        LocalDate today = LocalDate.now(UK);
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/fixtures", Map.of(
                "from", today.toString(), "to", today.plusDays(30).toString(), "limit", String.valueOf(GoalStats.PAGE)));
    }

    @Override
    public Map<String, Object> table(String league) {
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/standings", Map.of());
    }

    @Override
    public Map<String, Object> scorers(String league) {
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/top-scorers", Map.of());
    }

    /** A page of this season's results, newest first (page 1: the newest 100). */
    @Override
    public Map<String, Object> results(String league, int page) {
        return resultsPage(league, page);
    }

    /** A team's players and their season so far; only teams GOAL API knows are listed (RefreshLists). */
    @Override
    public Map<String, Object> squad(long team) {
        String goalId = tables.goalId(team).orElseThrow(() -> new IllegalStateException("GOAL API doesn't know team " + team));
        return api.getJson("/teams/" + goalId + "/players", Map.of("limit", String.valueOf(GoalStats.PAGE)));
    }

    /** A page of a league's history: its results, newest first, back to last season's start (100 a page). */
    @Override
    public Map<String, Object> history(String league, int page) {
        return resultsPage(league, page);   // the same list read further back (GoalSavers.History keeps last season's)
    }

    private Map<String, Object> resultsPage(String league, int page) {
        return api.getJson("/leagues/" + GoalShapes.league(league) + "/results",
                Map.of("limit", String.valueOf(GoalStats.PAGE), "offset", String.valueOf((page - 1) * GoalStats.PAGE)));
    }

    /** Previous meetings of a saved fixture's two teams (saved by GoalSavers.HeadToHead); only when GOAL API knows both. */
    @Override
    public Map<String, Object> headToHead(long game) {
        String path = stats.headToHeadPath(game).orElseThrow(() -> new IllegalStateException("GOAL API doesn't know game " + game + "'s teams"));
        return api.getJson(path, Map.of());
    }

    /** A game's line-ups by GOAL API's fixture id (saved by GoalSavers.Lineups). */
    @Override
    public Map<String, Object> lineups(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/lineups", Map.of());
    }

    /** A game's videos by GOAL API's fixture id (saved by GoalSavers.Highlights). */
    @Override
    public Map<String, Object> highlights(String fixture) {
        return api.getJson("/videos/match/" + fixture, Map.of());
    }

    /** Today's games in a competition, by GOAL API's league id (Live Stats' list). */
    @Override
    public Map<String, Object> todaysGames(String leagueId, String date) {
        return api.getJson("/leagues/" + leagueId + "/fixtures", Map.of("from", date, "to", date));
    }

    /** A day's games in a competition, with their scores, minutes and status (Live Stats' refresh). */
    @Override
    public Map<String, Object> day(String leagueId, String date) {
        return api.getJson("/fixtures/date/" + date, Map.of("leagueId", leagueId));
    }

    @Override
    public Map<String, Object> liveStats(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/statistics", Map.of());
    }

    @Override
    public Map<String, Object> goals(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/events", Map.of());
    }

    @Override
    public Map<String, Object> cards(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/cards", Map.of());
    }

    @Override
    public Map<String, Object> subs(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/substitutions", Map.of());
    }

    @Override
    public Map<String, Object> commentary(String fixture) {
        return api.getJson("/fixtures/" + fixture + "/commentary", Map.of());
    }
}
