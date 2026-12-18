package io.github.freid001.sportsbettingassistant.controller;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;
import io.github.clockworkcastle.quartermaster.api.ApiAnswer;
import io.github.clockworkcastle.quartermaster.api.Items;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.StatsRefreshService;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalStats;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;

/**
 * Match-page stats (from GOAL API). Everything except head to head is saved by
 * "Refresh Matches" (StatsRefreshService) in the tables; these endpoints only read them.
 * Head to head is one call the first time a match page needs it.
 */
@Tag(name = "Match stats", description = "Refresh Matches (GOAL API: teams, results, fixtures, tables, scorers, squads) and the saved stats the match pages read. Reading is free: only Refresh Matches and a first head to head call GOAL API.")
@RestController
@RequestMapping("/api/football")
public class FootballStatsController {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9]{2,5}");
    private static final Set<String> STATUSES = Set.of("FINISHED", "SCHEDULED");

    private final GoalStats goal;
    private final StatsRefreshService refresh;
    private final FootballRepository tables;
    private final StewardEndpoints endpoints;   // head to head: Steward's endpoint (GoalEndpoints.headToHead)
    /** Head to head saved before it was an endpoint, noted in Steward's fetch log (once a run each). */
    private final Set<Long> carried = ConcurrentHashMap.newKeySet();

    public FootballStatsController(GoalStats goal, StatsRefreshService refresh, FootballRepository tables, StewardEndpoints endpoints) {
        this.goal = goal;
        this.refresh = refresh;
        this.tables = tables;
        this.endpoints = endpoints;
    }

    // ---- Refresh Matches (background) ----

    @Operation(summary = "Start Refresh Matches", description = "Runs in the background: GET /api/football/stats/refresh for its progress. Uses GOAL API calls (see /stats/estimate first).", parameters = {@Parameter(name = "results", description = "Results, fixtures and tables", example = "true"), @Parameter(name = "squads", description = "Squads of teams playing soon", example = "true"), @Parameter(name = "players", description = "Top scorers", example = "true"), @Parameter(name = "history", description = "Also last season's results and any missing ones (see historyCalls in /stats/estimate)", example = "false"), @Parameter(name = "squadsLimit", description = "At most this many squads, soonest games first (Steward's What Fits); -1: all due", example = "48")})
    @PostMapping("/stats/refresh")
    public ApiAnswer<StatsRefreshService.Status> startRefresh(@RequestParam(defaultValue = "true") boolean results,
                                                   @RequestParam(defaultValue = "true") boolean squads,
                                                   @RequestParam(defaultValue = "true") boolean players,
                                                   @RequestParam(defaultValue = "false") boolean history,
                                                   @RequestParam(defaultValue = "-1") int squadsLimit) {
        refresh.start(new StatsRefreshService.Parts(results, squads, players, history, squadsLimit));
        return ApiAnswer.of(refresh.status());
    }

    @Operation(summary = "Refresh Matches progress", description = "Running or not, steps done of total, the current step, when it started and finished, and any errors.")
    @GetMapping("/stats/refresh")
    public ApiAnswer<StatsRefreshService.Status> refreshStatus() {
        return ApiAnswer.of(refresh.status());
    }

    /** What Refresh Matches would cost now (no calls): competitions, those with games, squads due. */
    @Operation(summary = "What Refresh Matches would cost", description = "Competitions, those with games coming up, and squads due. No calls.")
    @GetMapping("/stats/estimate")
    public ApiAnswer<StatsRefreshService.RefreshEstimate> refreshEstimate() {
        return ApiAnswer.of(refresh.estimate());
    }

    // ---- Data for the match page ----

    /** A team's recent results, from the saved competition results (no calls). */
    @Operation(summary = "A team's recent results", description = "From the saved results. No calls.", parameters = {@Parameter(name = "id", description = "The team's id", example = "57")})
    @GetMapping("/data/teams/{id}/matches")
    public ApiAnswer<Items<StatsAnswers.Match>> teamMatches(@PathVariable long id) {
        return ApiAnswer.of(Items.of(tables.teamResults(id).orElseThrow(FootballStatsController::notSaved)));
    }

    /** A team's squad: every player and his position (saved by Refresh Matches; no calls). */
    @Operation(summary = "A team's squad", description = "Every player and his position, as saved by Refresh Matches. No calls.", parameters = {@Parameter(name = "id", description = "The team's id", example = "57")})
    @GetMapping("/data/teams/{id}/squad")
    public ApiAnswer<Items<StatsAnswers.SquadPlayer>> teamSquad(@PathVariable long id) {
        return ApiAnswer.of(Items.of(tables.squad(id).orElseThrow(FootballStatsController::notSaved)));
    }

    /** A competition's fixtures (SCHEDULED) or results (FINISHED), e.g. CL. */
    @Operation(summary = "A competition's fixtures or results", description = "No calls.", parameters = {@Parameter(name = "code", description = "The competition code", example = "PL"), @Parameter(name = "status", description = "SCHEDULED (fixtures) or FINISHED (results)", example = "FINISHED")})
    @GetMapping("/data/competitions/{code}/matches")
    public ApiAnswer<Items<StatsAnswers.Match>> competitionMatches(@PathVariable String code,
                                                                   @RequestParam(defaultValue = "SCHEDULED") String status) {
        checkCode(code);
        if (!STATUSES.contains(status)) {
            throw new IllegalArgumentException("status must be FINISHED or SCHEDULED");
        }
        return ApiAnswer.of(Items.of(tables.competitionMatches(code, status).orElseThrow(FootballStatsController::notSaved)));
    }

    /** League table, e.g. PL, BL1, CL: GOAL API's saved table, else worked out from the saved results (no call). */
    @Operation(summary = "League table", description = "GOAL API's saved table, else worked out from the saved results. No calls.", parameters = {@Parameter(name = "code", description = "The competition code, e.g. PL, BL1, CL", example = "PL")})
    @GetMapping("/data/competitions/{code}/standings")
    public ApiAnswer<StatsAnswers.Standings> standings(@PathVariable String code) {
        checkCode(code);
        return ApiAnswer.of(tables.standings(code).orElseThrow(FootballStatsController::notSaved));
    }

    /** Top scorers in a competition (goals, assists, penalties, games played). */
    @Operation(summary = "Top scorers", description = "Goals, assists, penalties and games played.", parameters = {@Parameter(name = "code", description = "The competition code", example = "PL")})
    @GetMapping("/data/competitions/{code}/scorers")
    public ApiAnswer<StatsAnswers.Scorers> scorers(@PathVariable String code) {
        checkCode(code);
        return ApiAnswer.of(tables.scorers(code).orElseGet(StatsAnswers.Scorers::none));   // optional: empty, not an error
    }

    /**
     * Previous meetings of the two teams in a saved fixture: 1 GOAL API call the first time,
     * then the saved copy for a week (an old copy is used if the API refuses).
     */
    @Operation(summary = "Head to head", description = "Previous meetings of the two teams: 1 GOAL API call the first time, then the saved copy for a week.", parameters = {@Parameter(name = "id", description = "The fixture's id", example = "119")})
    @GetMapping("/data/matches/{id}/head2head")
    public ApiAnswer<StatsAnswers.HeadToHead> headToHead(@PathVariable long id) {
        Optional<Instant> savedAt = tables.headToHeadSavedAt(id);
        boolean saved = savedAt.isPresent();
        if (saved && carried.add(id)) {   // its saved time is when it was fetched (the saver writes both together)
            endpoints.fetched(GoalEndpoints::headToHead, id, savedAt.get());
        }
        if (!goal.configured() || goal.headToHeadPath(id).isEmpty()) {     // GOAL API doesn't know the teams: no call
            return ApiAnswer.of(saved ? tables.headToHead(id).orElseThrow() : StatsAnswers.HeadToHead.none());
        }
        try {   // Steward fetches it when due (never, or over a week ago), saved by GoalSavers.HeadToHead
            return ApiAnswer.of(endpoints.read(GoalEndpoints::headToHead, id,
                    () -> tables.headToHead(id).orElseGet(StatsAnswers.HeadToHead::none)));
        } catch (RuntimeException e) {
            if (!saved) {
                throw new IllegalStateException(e.getMessage(), e);   // 503: GOAL API didn't answer and nothing's saved
            }
            return ApiAnswer.of(tables.headToHead(id).orElseThrow());  // the old copy
        }
    }

    /** 404 telling the page to click Refresh Matches. */
    private static ErrorResponseException notSaved() {
        return new ErrorResponseException(HttpStatus.NOT_FOUND,
                ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Nothing saved yet: Refresh Matches"), null);
    }

    private static void checkCode(String code) {
        if (!CODE.matcher(code).matches()) {
            throw new IllegalArgumentException("Bad competition code");
        }
    }
}
