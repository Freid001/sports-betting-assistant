package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.util.Map;

import io.github.clockworkcastle.steward.endpoint.Describe;
import io.github.clockworkcastle.steward.endpoint.ForEach;
import io.github.clockworkcastle.steward.endpoint.SaveWith;
import io.github.clockworkcastle.steward.endpoint.StaleAfter;
import io.github.clockworkcastle.steward.endpoint.StaleOn;
import io.github.clockworkcastle.steward.endpoint.StewardApi;
import io.github.freid001.sportsbettingassistant.model.actions.NewSeason;

/**
 * Refresh Matches' GOAL API calls, as Steward endpoints (steward-endpoints): what each fetches, for which values, when
 * it's due, where its answer is saved and how it reads in the Settings pop-ups. GoalCalls makes them; Steward plans,
 * counts and logs them. {@code league} is our competition code ("PL").
 */
@StewardApi("goal-api")
public interface GoalEndpoints {

    @ForEach(param = "league", values = "@refreshLists.competitions()")
    @StaleOn(NewSeason.class)                                     // once a season
    @SaveWith("@goalStats.saveTeams(#league, #response)")
    @Describe(what = "teams list", why = "its clubs and their GOAL API ids (once a season)", group = "league")
    Map<String, Object> teams(String league);

    @ForEach(param = "league", values = "@refreshLists.competitions()")
    @StaleAfter("6h")                                             // new games come into the 30 days, kick-offs move
    @SaveWith("@goalStats.saveFixtures(#league, #response)")
    @Describe(what = "fixtures", why = "kick-off times for the next 30 days", group = "league")
    Map<String, Object> fixtures(String league);
}
