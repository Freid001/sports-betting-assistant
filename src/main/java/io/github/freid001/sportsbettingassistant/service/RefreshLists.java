package io.github.freid001.sportsbettingassistant.service;

import java.util.ArrayList;
import java.util.List;

import org.springframework.stereotype.Component;

import io.github.freid001.sportsbettingassistant.model.Competitions;

/**
 * The lists Refresh Matches' endpoints are called for (their @ForEach values, as {@code @refreshLists}): my
 * competitions GOAL API has, from the tournaments with odds. From what's saved and the settings: no calls.
 */
@Component("refreshLists")
public class RefreshLists {

    private final OddsCacheService odds;

    public RefreshLists(OddsCacheService odds) {
        this.odds = odds;
    }

    /** My competitions GOAL API has (not only those with saved odds), in the settings' order. */
    public List<String> competitions() {
        List<String> mine = new ArrayList<>();
        for (String sport : odds.tournaments()) {
            String code = Competitions.CODES.get(OddsCacheService.footballName(sport));
            if (code != null && Competitions.GOAL_LEAGUES.containsKey(code) && !mine.contains(code)) {
                mine.add(code);
            }
        }
        return mine;
    }
}
