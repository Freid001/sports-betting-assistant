package io.github.freid001.sportsbettingassistant.service;

import java.util.Map;

import io.github.clockworkcastle.steward.EndpointCall;
import io.github.clockworkcastle.steward.StewardEndpoints;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;

/**
 * Live Stats' GOAL API calls, through Steward (live-stats-endpoints): each is GoalEndpoints' call, checked, counted,
 * saved and logged by Steward. Its saver (GoalSavers.Live) hands the answer back here, and the live part that asked
 * keeps it. Only used inside LiveService's lock, on the thread that fetches.
 */
final class LiveCalls {

    private final StewardEndpoints endpoints;
    private Map<String, Object> answer;   // the answer GoalSavers.Live just handed back

    LiveCalls(StewardEndpoints endpoints) {
        this.endpoints = endpoints;
    }

    /** GoalSavers.Live: the answer to the call being made. */
    void answered(Map<String, Object> response) {
        answer = response;
    }

    Map<String, Object> todaysGames(String leagueId, String date) {
        return fetch(endpoints.call(GoalEndpoints::todaysGames, leagueId, date));
    }

    Map<String, Object> day(String leagueId, String date) {
        return fetch(endpoints.call(GoalEndpoints::day, leagueId, date));
    }

    Map<String, Object> stats(String fixture) {
        return fetch(endpoints.call(GoalEndpoints::liveStats, fixture));
    }

    Map<String, Object> goals(String fixture) {
        return fetch(endpoints.call(GoalEndpoints::goals, fixture));
    }

    Map<String, Object> cards(String fixture) {
        return fetch(endpoints.call(GoalEndpoints::cards, fixture));
    }

    Map<String, Object> subs(String fixture) {
        return fetch(endpoints.call(GoalEndpoints::subs, fixture));
    }

    Map<String, Object> commentary(String fixture) {
        return fetch(endpoints.call(GoalEndpoints::commentary, fixture));
    }

    /** A game Live Stats no longer keeps: Steward's notes of its calls go too (no call). */
    void forget(Map<String, Object> fixture) {
        String id = String.valueOf(fixture.get("id"));
        String league = String.valueOf(fixture.get("leagueId")), date = String.valueOf(fixture.get("date"));
        endpoints.call(GoalEndpoints::liveStats, id).evict();
        endpoints.call(GoalEndpoints::goals, id).evict();
        endpoints.call(GoalEndpoints::cards, id).evict();
        endpoints.call(GoalEndpoints::subs, id).evict();
        endpoints.call(GoalEndpoints::commentary, id).evict();
        endpoints.call(GoalEndpoints::day, league, date).evict();
        endpoints.call(GoalEndpoints::todaysGames, league, date).evict();
    }

    /** Fetches the call now, whatever its age, and returns what its saver handed back. */
    private Map<String, Object> fetch(EndpointCall call) {
        answer = null;
        try {
            call.fetch();
            if (answer == null) {
                throw new IllegalStateException("GOAL API sent nothing for " + call);
            }
            return answer;
        } finally {
            answer = null;
        }
    }
}
