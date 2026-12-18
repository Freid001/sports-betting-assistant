package io.github.freid001.sportsbettingassistant.service;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

import org.springframework.stereotype.Component;

import io.github.clockworkcastle.steward.endpoint.Values;
import io.github.freid001.sportsbettingassistant.config.StatsProperties;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.FootballRepository;

/**
 * What Refresh Matches' endpoints are called for (their @ForEach values: Mine, ResultsLeagues...): my competitions,
 * those with games in the next 30 days and the leagues their clubs play in, and the teams playing in the next 2
 * weeks. From what's saved and the settings: no calls.
 */
@Component
public class RefreshLists {

    static final int SQUAD_DAYS = 14;                                 // squads for teams playing within 2 weeks
    static final List<String> DEFAULT_LEAGUES = List.of("PL", "ELC", "BL1", "SA", "PD", "FL1", "DED", "PPL");

    private final OddsCacheService odds;
    private final FootballRepository tables;
    private final List<String> leagues;
    private final boolean leagueScorers;
    private final boolean otherLeagues;   // also the domestic leagues of the clubs (off: saves ~19 calls a refresh)

    public RefreshLists(OddsCacheService odds, FootballRepository tables, StatsProperties stats) {
        this.odds = odds;
        this.tables = tables;
        this.leagueScorers = stats.leagueScorers();
        this.otherLeagues = stats.otherLeagues();
        this.leagues = stats.leagues() == null ? DEFAULT_LEAGUES : List.copyOf(stats.leagues());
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

    /** Mine with games in the next 30 days; before any fixtures are saved, all of mine (better too many than few). */
    public List<String> withGames() {
        List<String> playing = tables.competitionsPlayingWithin(30);
        return playing.isEmpty() ? competitions() : competitions().stream().filter(playing::contains).toList();
    }

    /** The domestic leagues the clubs of these competitions play in (e.g. Bundesliga for Bayern), not already in them. */
    public List<String> otherLeagues(List<String> of) {
        List<String> needed = new ArrayList<>();
        if (!otherLeagues) {
            return needed;   // a team's history is its games in my competitions only (e.g. Champions League games)
        }
        for (String code : of) {
            for (String country : tables.countries(code)) {
                String league = Competitions.COUNTRY_LEAGUES.get(country);
                if (league != null && leagues.contains(league) && !of.contains(league) && !needed.contains(league)) {
                    needed.add(league);
                }
            }
        }
        return needed;
    }

    /** Results and tables: competitions with games, then the other leagues their clubs play in. */
    public List<String> resultsLeagues() {
        List<String> with = withGames();
        List<String> all = new ArrayList<>(with);
        all.addAll(otherLeagues(with));
        return all;
    }

    /** Top scorers: competitions with games, mine whose table needs reading again, and (if wanted) the other leagues. */
    public List<String> scorersLeagues() {
        List<String> with = withGames();
        List<String> all = new ArrayList<>(with);
        competitions().stream().filter(c -> !all.contains(c) && tables.scorersNeedReread(c)).forEach(all::add);
        if (leagueScorers) {
            otherLeagues(with).stream().filter(c -> !all.contains(c)).forEach(all::add);
        }
        return all;
    }

    /** Teams playing in the next 2 weeks that GOAL API knows, soonest game first. */
    public List<Long> teamsPlayingSoon() {
        return tables.teamsPlayingWithin(SQUAD_DAYS).stream().filter(id -> tables.goalId(id).isPresent()).toList();
    }

    public boolean leagueScorers() {
        return leagueScorers;
    }

    /** History's leagues: my competitions, then the leagues their clubs play in (if those are fetched). */
    public List<String> historyLeagues() {
        List<String> all = new ArrayList<>(competitions());
        otherLeagues(competitions()).stream().filter(c -> !all.contains(c)).forEach(all::add);
        return all;
    }

    /** The leagues the settings allow (History, other leagues). */
    public List<String> leagues() {
        return leagues;
    }

    // ---- the endpoints' @ForEach values (GoalEndpoints)

    /** My competitions: teams lists and fixtures. */
    public record Mine(RefreshLists lists) implements Values {
        public Collection<?> values() { return lists.competitions(); }
    }

    /** Results and tables. */
    public record ResultsLeagues(RefreshLists lists) implements Values {
        public Collection<?> values() { return lists.resultsLeagues(); }
    }

    /** Top scorers. */
    public record ScorersLeagues(RefreshLists lists) implements Values {
        public Collection<?> values() { return lists.scorersLeagues(); }
    }

    /** History: my competitions and the leagues their clubs play in (if those are fetched). */
    public record HistoryLeagues(RefreshLists lists) implements Values {
        public Collection<?> values() { return lists.historyLeagues(); }
    }

    /**
     * Squads. Before any fixtures are saved, which teams play soon isn't known: at most every club in my competitions
     * (Steward lists "up to" that many; nothing is fetched until the fixtures say which).
     */
    public record TeamsPlayingSoon(RefreshLists lists) implements Values {
        public Collection<?> values() { return lists.teamsPlayingSoon(); }

        @Override
        public java.util.OptionalLong atMost() {
            return lists.fixturesKnown() ? java.util.OptionalLong.empty() : java.util.OptionalLong.of(lists.clubs());
        }
    }

    /** Any fixtures saved in the next 30 days (before then, which teams play soon isn't known). */
    boolean fixturesKnown() {
        return !tables.competitionsPlayingWithin(30).isEmpty();
    }

    /** Every club in my competitions (the most squads there can be). */
    long clubs() {
        return competitions().stream().mapToInt(c -> Competitions.CLUBS.getOrDefault(c, 0)).sum();
    }

    /** All five, for StewardEndpoints outside Spring (tests). */
    public Object[] forEach() {
        return new Object[] {new Mine(this), new ResultsLeagues(this), new ScorersLeagues(this), new HistoryLeagues(this), new TeamsPlayingSoon(this)};
    }
}
