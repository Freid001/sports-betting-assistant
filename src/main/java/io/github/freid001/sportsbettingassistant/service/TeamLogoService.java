package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.model.Failures;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.model.stats.StatsAnswers;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalEndpoints;

/**
 * Team badges from GOAL API. One call per competition (Steward's teams call, the same Refresh Matches makes) returns
 * every team with its badge and country; they are saved in the teams tables and reused, so badges normally cost no
 * calls. The badge pictures come from GOAL API's media site, loaded by the browser: they aren't API calls.
 */
@Service
public class TeamLogoService {

    private static final Logger log = LoggerFactory.getLogger(TeamLogoService.class);

    private final GoalEndpoints goal;   // Steward's: the teams call checked, counted, saved and logged
    private final GoalApiClient client;
    private final FootballRepository tables;
    private final Set<String> failedToday = ConcurrentHashMap.newKeySet();   // tried once today: not on every page load

    /** Clear Data (Settings): crests can be fetched again. */
    @EventListener
    public void onCleared(Store.DataCleared e) {
        failedToday.clear();
    }

    public TeamLogoService(GoalEndpoints goal, GoalApiClient client, FootballRepository tables) {
        this.goal = goal;
        this.client = client;
        this.tables = tables;
    }

    public boolean hasKey() {
        return client.configured();
    }

    /**
     * A tournament's teams with their badges. Uses the saved
     * list unless {@code refresh} is true. Empty if no key is set and nothing is saved. A tournament we have no
     * competition for gets every saved team, marked "all" so pages match names strictly.
     */
    public Optional<StatsAnswers.Teams> teams(String tournament, boolean refresh) {
        String code = Competitions.CODES.get(tournament);
        if (code == null) {
            List<StatsAnswers.CrestTeam> teams = tables.allTeams();
            return teams.isEmpty() ? Optional.empty() : Optional.of(new StatsAnswers.Teams(teams, true));
        }
        Optional<StatsAnswers.Teams> saved = tables.teams(code);
        String today = code + "|" + LocalDate.now();
        if ((!refresh && saved.isPresent()) || !hasKey() || (!refresh && failedToday.contains(today))) {
            return saved;
        }
        try {
            goal.teams(code);   // saved with its fetch (GoalStats.saveTeams)
        } catch (RuntimeException e) {
            failedToday.add(today);
            log.warn("GOAL API teams for {} failed: {}", code, Failures.forLog(e));
            return saved;
        }
        return tables.teams(code);
    }
}
