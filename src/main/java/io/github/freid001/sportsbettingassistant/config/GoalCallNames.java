package io.github.freid001.sportsbettingassistant.config;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.CallNames;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * How Refresh Matches' calls read in the Settings pop-ups (Steward's calls lists): a competition code as its name
 * ("Premier League"), a team id as its name, and a squad grouped under its next kick-off ("Playing Sat 20 Dec").
 */
@Component
public class GoalCallNames implements CallNames {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK).withZone(ZoneId.of("Europe/London"));
    private static final int SQUAD_DAYS = 14;

    private final FootballRepository tables;

    public GoalCallNames(FootballRepository tables) {
        this.tables = tables;
    }

    @Override
    public String name(String param, Object value) {
        return switch (param) {
            case "league" -> Competitions.NAMES.getOrDefault(String.valueOf(value), String.valueOf(value));
            case "team" -> next(value).map(FootballRepository.TeamNext::name).orElse(null);
            default -> null;
        };
    }

    @Override
    public String group(String param, Object value) {
        if (param.equals("team")) {
            return next(value).map(t -> "Playing " + DAY.format(t.kickoff())).orElse(null);
        }
        return name(param, value);
    }

    private java.util.Optional<FootballRepository.TeamNext> next(Object team) {
        long id = ((Number) team).longValue();
        return tables.nextGames(SQUAD_DAYS).stream().filter(t -> t.id() == id).findFirst();
    }
}
