package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.util.Map;

import io.github.clockworkcastle.steward.endpoint.Describe;
import io.github.clockworkcastle.steward.endpoint.ForEach;
import io.github.clockworkcastle.steward.endpoint.Pages;
import io.github.clockworkcastle.steward.endpoint.SaveWith;
import io.github.clockworkcastle.steward.endpoint.StaleAfter;
import io.github.clockworkcastle.steward.endpoint.StaleOn;
import io.github.clockworkcastle.steward.endpoint.StewardApi;
import io.github.freid001.sportsbettingassistant.model.actions.GameFinished;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;

/**
 * Refresh Matches' GOAL API calls, as Steward endpoints (steward-endpoints): what each fetches, for which values, when
 * it's due, where its answer is saved and how it reads in the Settings pop-ups. GoalCalls makes them; Steward plans,
 * counts and logs them. {@code league} is our competition code ("PL").
 */
@StewardApi("goal-api")
public interface GoalEndpoints {

    /** Why a competition's results, table or top scorers aren't due, in the pop-ups. */
    String NOT_FINISHED = "no game finished since the last refresh";

    @ForEach(param = "league", values = "@refreshLists.competitions()")
    @StaleOn(NewSeason.class)                                     // once a season
    @SaveWith("@goalStats.saveTeams(#league, #response)")
    @Describe(what = "teams list", why = "its clubs and their GOAL API ids (once a season)", group = "league", notDue = "saved this season")
    Map<String, Object> teams(String league);

    @ForEach(param = "league", values = "@refreshLists.competitions()")
    @StaleAfter("6h")                                             // new games come into the 30 days, kick-offs move
    @SaveWith("@goalStats.saveFixtures(#league, #response)")
    @Describe(what = "fixtures", why = "kick-off times for the next 30 days", group = "league", notDue = "saved under 6 hours ago")
    Map<String, Object> fixtures(String league);

    @ForEach(param = "league", values = "@refreshLists.resultsLeagues()", after = "fixtures")
    @Pages(param = "page", atMost = GoalStats.MAX_PAGES, until = "@goalStats.lastResultsPage(#league)")
    @StaleOn(GameFinished.class)                                  // a game in that league has finished
    @SaveWith("@goalStats.saveResultsPage(#league, #page, #response)")
    @Describe(what = "results", why = "scores for form and the model", group = "league", notDue = NOT_FINISHED)
    Map<String, Object> results(String league, int page);

    @ForEach(param = "league", values = "@refreshLists.resultsLeagues()", after = "fixtures")
    @StaleOn(GameFinished.class)
    @SaveWith("@goalStats.saveStandings(#league, #response)")
    @Describe(what = "table", why = "league positions", group = "league", notDue = NOT_FINISHED)
    Map<String, Object> table(String league);

    @ForEach(param = "league", values = "@refreshLists.scorersLeagues()", after = "fixtures")
    @StaleOn(GameFinished.class)                                  // and read again once its table updates: GoalStaleness
    @SaveWith("@goalStats.saveScorers(#league, #response)")
    @Describe(what = "top scorers", why = "goalscorers for the player odds and pop-ups", group = "league", notDue = NOT_FINISHED)
    Map<String, Object> scorers(String league);

    @ForEach(param = "team", values = "@refreshLists.teamsPlayingSoon()", after = "fixtures")
    @StaleOn(GameFinished.class)                                  // the team has played: its players' season stats moved
    @SaveWith("@goalStats.saveSquad(#team, #response)")
    @Describe(what = "squad", why = "players and their season stats for the match page", group = "team", notDue = "saved after their last game")
    Map<String, Object> squad(long team);
}
