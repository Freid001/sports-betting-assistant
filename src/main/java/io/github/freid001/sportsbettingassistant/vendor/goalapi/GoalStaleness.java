package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Map;

import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.StalenessPolicy;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/** A top scorers table read before GOAL API's update is due again, once (Steward asks before its other rules). */
@Component
public class GoalStaleness implements StalenessPolicy {

    private final FootballRepository tables;

    public GoalStaleness(FootballRepository tables) {
        this.tables = tables;
    }

    @Override
    public Duration staleAfter(Method endpoint, Map<String, Object> args) {
        return endpoint.getName().equals("scorers") && tables.scorersNeedReread((String) args.get("league")) ? Duration.ZERO : null;
    }
}
