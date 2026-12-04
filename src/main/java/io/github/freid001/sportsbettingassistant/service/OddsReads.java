package io.github.freid001.sportsbettingassistant.service;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.model.odds.GameOdds;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;

/** Reading the saved odds for the pages: free, nothing is fetched. Part of {@link OddsCacheService}. */
final class OddsReads {

    /** A game stays in the list until this long after kick-off (so today's games, live and just played, are there). */
    static final Duration LIST_AFTER_KICKOFF = Duration.ofHours(12);

    private final OddsRepository odds;
    private final GameRepository games;

    OddsReads(OddsRepository odds, GameRepository games) {
        this.odds = odds;
        this.games = games;
    }

    /** A sport's saved odds as the provider listed them (no games of ours added); empty if nothing's saved. */
    Optional<SavedOdds> read(String sport) {
        List<OddsRepository.SavedMatch> saved = odds.events(sport);
        Optional<OddsRepository.Fetch> fetch = odds.header(sport);
        if (fetch.isEmpty() && saved.isEmpty()) {
            return Optional.empty();
        }
        List<GameOdds> events = saved.stream().map(s -> game(s.match().id(), null, s, null)).toList();
        return Optional.of(answer(fetch.orElse(OddsRepository.Fetch.none(sport)), events));
    }

    /**
     * The Football page's games for one of my tournaments: GOAL API's games (saved by Refresh Matches) from 12 hours
     * ago to {@code days} ahead, each with our game id as {@code id}, the odds provider's id as {@code oddsId} and its
     * saved odds when it's matched to one. Empty if there are none.
     */
    Optional<SavedOdds> readGames(String sport, int days) {
        games.linkOddsEvents();   // games saved by Refresh Matches since: matched to the odds events now
        String code = Competitions.CODES.get(OddsCacheService.footballName(sport));
        if (code == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        String from = now.minus(LIST_AFTER_KICKOFF).truncatedTo(ChronoUnit.SECONDS).toString();
        String to = now.plus(days, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS).toString();
        Map<String, OddsRepository.SavedMatch> priced = new LinkedHashMap<>();
        odds.events(sport).forEach(s -> priced.put(s.match().id(), s));
        List<GameOdds> list = new ArrayList<>();
        for (OddsRepository.Game g : odds.games(code, from, to)) {
            OddsRepository.SavedMatch s = g.oddsId() == null ? null : priced.get(g.oddsId());
            String result = "FINISHED".equals(g.status()) && g.homeGoals() != null && g.awayGoals() != null
                    ? g.homeGoals() + "–" + g.awayGoals() : null;   // a finished game's score, e.g. "2–1"
            if (s != null) {
                list.add(game(String.valueOf(g.id()), g.oddsId(), s, result));   // the provider's spelling of the names
            } else {
                Match listed = new Match(String.valueOf(g.id()), sport, Competitions.NAMES.get(code), g.kickoffAt(),
                        g.home(), g.away(), List.of());
                list.add(new GameOdds(listed.id(), null, g.id(), g.homeTeamId(), g.awayTeamId(), sport,
                        listed.competitionName(), listed.kickoffAt(), g.home(), g.away(), Map.of(), List.of(), result));
            }
        }
        if (list.isEmpty()) {
            return Optional.empty();
        }
        list.sort(Comparator.comparing(e -> String.valueOf(e.kickoffAt())));
        return Optional.of(answer(odds.header(sport).orElse(OddsRepository.Fetch.none(sport)), list));
    }

    private static GameOdds game(String id, String oddsId, OddsRepository.SavedMatch s, String result) {
        Match m = s.match();
        return new GameOdds(id, oddsId, s.gameId(), s.homeTeamId(), s.awayTeamId(), m.sportKey(), m.competitionName(),
                m.kickoffAt(), m.homeName(), m.awayName(), s.extrasFetchedAt(), m.bookmakers(), result);
    }

    private static SavedOdds answer(OddsRepository.Fetch f, List<GameOdds> events) {
        return new SavedOdds(f.sport(), f.fetchedAt(), f.days(), f.creditsUsed(), f.markets(), f.bookmakers(), events);
    }
}
