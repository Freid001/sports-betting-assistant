package io.github.freid001.sportsbettingassistant.config;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.CallNames;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;
import io.github.freid001.sportsbettingassistant.service.OddsPlan;

/**
 * How calls read in the Settings pop-ups (Steward's calls lists): GOAL API's competition code and team id as their
 * names ("Premier League"), a squad grouped under its next kick-off ("Playing Sat 20 Dec"); The Odds API's sport as its
 * competition, an event as its match ("Arsenal v Chelsea · Sat 20 Dec") and markets in plain words.
 */
@Component
public class ApiCallNames implements CallNames {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK).withZone(ZoneId.of("Europe/London"));
    private static final int SQUAD_DAYS = 14;

    private final FootballRepository tables;

    public ApiCallNames(FootballRepository tables) {
        this.tables = tables;
    }

    @Override
    public String name(String param, Object value) {
        return switch (param) {
            case "league" -> Competitions.NAMES.getOrDefault(String.valueOf(value), String.valueOf(value));
            case "team" -> next(value).map(FootballRepository.TeamNext::name).orElse(null);
            case "sport" -> OddsPlan.competitionName(String.valueOf(value));                 // The Odds API's
            case "event" -> match(String.valueOf(value));
            case "markets" -> OddsPlan.marketNames(String.valueOf(value));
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

    /** A coming match by The Odds API's event id: "Arsenal v Chelsea · Sat 20 Dec". */
    private String match(String event) {
        return tables.upcomingOddsGames(30).stream().filter(g -> g.event().equals(event)).findFirst()
                .map(g -> g.home() + " v " + g.away() + " · " + DAY.format(g.kickoff())).orElse(null);
    }
}
