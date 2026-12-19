package io.github.freid001.sportsbettingassistant.vendor.goalapi;

import java.lang.reflect.Method;
import java.time.Duration;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.ObjectFactory;
import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.StalenessPolicy;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.LiveService;

/**
 * Steward's rules that need logic, asked before its others: a top scorers table read before GOAL API's update is due
 * again, once; and Live Stats' calls, due by the clocks the live refresh keeps (LiveService.staleAfter).
 */
@Component
public class GoalStaleness implements StalenessPolicy {

    private static final Set<String> LIVE = Set.of("day", "liveStats", "commentary");

    private final FootballRepository tables;
    private final ObjectFactory<LiveService> live;   // looked up when asked: Live Stats needs Steward's endpoints

    public GoalStaleness(FootballRepository tables, ObjectFactory<LiveService> live) {
        this.tables = tables;
        this.live = live;
    }

    @Override
    public Duration staleAfter(Method endpoint, Map<String, Object> args) {
        if (LIVE.contains(endpoint.getName())) {
            return live.getObject().staleAfter(endpoint.getName(), args);
        }
        return endpoint.getName().equals("scorers") && tables.scorersNeedReread((String) args.get("league")) ? Duration.ZERO : null;
    }
}
