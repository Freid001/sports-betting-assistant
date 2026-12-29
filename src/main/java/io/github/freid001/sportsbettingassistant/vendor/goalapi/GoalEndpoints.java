package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import io.github.clockworkcastle.steward.endpoint.Stale;
import io.github.clockworkcastle.steward.endpoint.SaveWith;
import io.github.clockworkcastle.steward.endpoint.RunsAt;
import static io.github.clockworkcastle.steward.Priority.OPTIONAL;
import io.github.clockworkcastle.steward.Spends;
import java.util.Map;

import io.github.clockworkcastle.steward.endpoint.Cost;
import io.github.clockworkcastle.steward.endpoint.Describe;
import io.github.clockworkcastle.steward.endpoint.ForEach;
import io.github.clockworkcastle.steward.endpoint.Pages;
import io.github.freid001.sportsbettingassistant.model.actions.GameFinished;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;
import io.github.freid001.sportsbettingassistant.service.RefreshLists;

/**
 * GOAL API's calls as Steward endpoints: Refresh Matches' (steward-endpoints) and History, the match page's head to
 * head, line-ups and highlights (goal-endpoints-rest), and Live Stats' (live-stats-endpoints): what each fetches, for
 * which values, when it's due, how it reads in the Settings pop-ups. GoalCalls makes them; Steward plans, counts, saves
 * and logs them. {@code league} is our competition code ("PL"); {@code leagueId} is GOAL API's own league id.
 */
@Spends("goal-api")
@Cost(1)                                                          // every call: 1 of the day's calls
public interface GoalEndpoints {

    /** Why a competition's results, table or top scorers aren't due, in the pop-ups. */
    String NOT_FINISHED = "no game finished since the last refresh";

    @ForEach(RefreshLists.Mine.class)
    @Stale(on = NewSeason.class)                                     // once a season
    @Describe(what = "teams list", why = "its clubs and their GOAL API ids (once a season)", group = "league", notDue = "saved this season")
    @SaveWith(GoalSavers.Teams.class)
    Map<String, Object> teams(String league);

    @ForEach(RefreshLists.Mine.class)
    @Stale(after = "6h")                                             // new games come into the 30 days, kick-offs move
    @Describe(what = "fixtures", why = "kick-off times for the next 30 days", group = "league", notDue = "saved under 6 hours ago")
    @SaveWith(GoalSavers.Fixtures.class)
    Map<String, Object> fixtures(String league);

    @ForEach(value = RefreshLists.ResultsLeagues.class, after = "fixtures")
    @Pages(param = "page", atMost = GoalStats.MAX_PAGES, until = GoalStats.ResultsDone.class, expect = GoalStats.ResultsPages.class)
    @Stale(on = GameFinished.class)                                  // a game in that league has finished
    @Describe(what = "results", why = "scores for form and the model", group = "league", notDue = NOT_FINISHED)
    @SaveWith(GoalSavers.Results.class)
    Map<String, Object> results(String league, int page);

    @ForEach(value = RefreshLists.ResultsLeagues.class, after = "fixtures")
    @Stale(on = GameFinished.class)
    @Describe(what = "table", why = "league positions", group = "league", notDue = NOT_FINISHED)
    @SaveWith(GoalSavers.Table.class)
    Map<String, Object> table(String league);

    @ForEach(value = RefreshLists.ScorersLeagues.class, after = "fixtures")
    @Stale(on = GameFinished.class)                                  // and read again once its table updates: GoalStaleness
    @Describe(what = "top scorers", why = "goalscorers for the player odds and pop-ups", group = "league", notDue = NOT_FINISHED)
    @SaveWith(GoalSavers.Scorers.class)
    Map<String, Object> scorers(String league);

    @ForEach(value = RefreshLists.TeamsPlayingSoon.class, after = "fixtures")
    @Stale(on = GameFinished.class)                                  // the team has played: its players' season stats moved
    @Describe(what = "squad", why = "players and their season stats for the match page", group = "team", notDue = "saved after their last game")
    @SaveWith(GoalSavers.Squad.class)
    Map<String, Object> squad(long team);

    @ForEach(RefreshLists.HistoryLeagues.class)
    @Pages(param = "page", atMost = GoalStats.HISTORY_PAGES, until = GoalStats.HistoryDone.class, expect = GoalStats.HistoryPages.class)
    @Stale(on = NewSeason.class)                                     // complete: not again until the next season
    @RunsAt(OPTIONAL)                                           // only while plenty is left
    @Describe(what = "history", why = "last season's results, for form and the model", group = "league", notDue = "saved this season")
    @SaveWith(GoalSavers.History.class)
    Map<String, Object> history(String league, int page);

    @Stale(after = "7d")
    @SaveWith(GoalSavers.HeadToHead.class)
    @Describe(what = "head to head", why = "the two teams' previous meetings", group = "game", notDue = "saved this week")
    Map<String, Object> headToHead(long game);

    @Stale(after = "forever")                                        // once announced; until then GoalSavers.Lineups says not saved
    @SaveWith(GoalSavers.Lineups.class)
    @Describe(what = "line-ups", why = "starters, subs and missing players", group = "fixture", notDue = "saved once announced")
    Map<String, Object> lineups(String fixture);

    @Stale(after = "forever")                                        // once a video is found
    @SaveWith(GoalSavers.Highlights.class)
    @Describe(what = "highlights", why = "the match's video", group = "fixture", notDue = "a video is saved")
    Map<String, Object> highlights(String fixture);

    // ---- Live Stats (live-stats-endpoints): each answer goes back to the live part that asked (GoalSavers.Live)

    @Stale(after = "3h")                                             // Refresh Games in the pop-up fetches it whatever its age
    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "today's games", why = "the games to follow in Live Stats", group = "leagueId", notDue = "listed under 3 hours ago")
    Map<String, Object> todaysGames(String leagueId, String date);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "scores", why = "a day's scores, minutes and status for the games followed", group = "leagueId")
    Map<String, Object> day(String leagueId, String date);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "match stats", why = "shots, corners and xG for a game being played", group = "fixture")
    Map<String, Object> liveStats(String fixture);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "goals", why = "who scored, read when the score changes", group = "fixture")
    Map<String, Object> goals(String fixture);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "cards", why = "who was booked, read when the stats show a new card", group = "fixture")
    Map<String, Object> cards(String fixture);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "subs", why = "who came on, read when the stats show a new sub", group = "fixture")
    Map<String, Object> subs(String fixture);

    @SaveWith(GoalSavers.Live.class)
    @Describe(what = "commentary", why = "the minute-by-minute commentary", group = "fixture")
    Map<String, Object> commentary(String fixture);
}
