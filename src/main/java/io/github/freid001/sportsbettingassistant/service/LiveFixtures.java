package io.github.freid001.sportsbettingassistant.service;

import io.github.freid001.sportsbettingassistant.json.JsonMaps;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.LiveRepository;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalApiClient;
import io.github.freid001.sportsbettingassistant.vendor.goalapi.GoalData;

/**
 * Live Stats' games: GOAL API's games of a day (kept and linked to our games, by their teams), a finished game's
 * score saved as its result, and the look-ups between our game ids, GOAL API's and The Odds API's. Used by
 * {@link LiveService} under its lock.
 */
final class LiveFixtures {

    private static final Logger log = LoggerFactory.getLogger(LiveFixtures.class);

    private static final ZoneId UK = ZoneId.of("Europe/London");

    private final GoalApiClient api;
    private final LiveState kept;
    private final GameRepository games;
    private final LiveRepository saved;
    private final Map<String, String> leagues;   // our tournament key -> GOAL API league id

    LiveFixtures(GoalApiClient api, LiveState kept, GameRepository games, LiveRepository saved, Map<String, String> leagues) {
        this.api = api;
        this.kept = kept;
        this.games = games;
        this.saved = saved;
        this.leagues = leagues;
    }

    /** That day's games in a competition (1 call), kept and linked. */
    void loadDay(String tournament, String league, String date) {
        for (Map<String, Object> g : GoalData.list(api.getJson("/fixtures/date/" + date, Map.of("leagueId", league)))) {
            put(GoalData.summary(g, tournament));
        }
    }

    /**
     * Keeps a GOAL API game's summary and links it to its game (once: by its teams' GOAL API ids, else their names),
     * so the odds and the match page find it by id.
     */
    void put(Map<String, Object> f) {
        String id = String.valueOf(f.get("id"));
        kept.fixtures.put(id, f);
        link(f);
        if (GoalData.isFinished(f)) {
            saveResult(id, f);   // finished in GOAL API's list: its score is the game's result (followed or not, no call)
        }
    }

    void link(Map<String, Object> f) {
        String id = String.valueOf(f.get("id")), code = Competitions.CODES.get(String.valueOf(f.get("tournament")));
        try {
            if (code == null || games.game(GameRepository.GOAL, id).isPresent()) {
                return;
            }
            Optional<Long> home = team(code, f, "home"), away = team(code, f, "away");
            if (home.isPresent() && away.isPresent()) {
                games.link(GameRepository.GOAL, id, code, GoalData.text(f, "kickoff"), home.get(), away.get());
            }
        } catch (RuntimeException e) {
            log.warn("Couldn't link GOAL API game {} to a game: {}", id, e.getMessage());
        }
    }

    Optional<Long> team(String code, Map<String, Object> f, String side) {
        String goalId = GoalData.text(f, side + "TeamGoalId");
        Optional<Long> byId = goalId == null ? Optional.empty()
                : saved.teamByGoalId(goalId);
        return byId.isPresent() ? byId : games.team(GameRepository.GOAL, code, GoalData.text(f, side));
    }

    /** A finished game as GOAL API's day list would give it, from what Refresh Matches saved (no call). */
    Map<String, Object> savedFixture(String id, long game, Map<String, Object> g, String tournament, String date) {
        Map<String, Object> f = new LinkedHashMap<>();
        f.put("id", id);
        f.put("tournament", tournament);
        f.put("leagueId", leagues.get(tournament));
        f.put("date", date);
        f.put("kickoff", g.get("kickoffAt"));
        f.put("home", teamName((Long) g.get("homeTeamId")));
        f.put("away", teamName((Long) g.get("awayTeamId")));
        f.put("homeScore", text((Long) g.get("homeGoals")));
        f.put("awayScore", text((Long) g.get("awayGoals")));
        f.put("status", "FINISHED");
        f.put("live", false);
        f.put("minute", "FT");
        f.put("period", "FULL_TIME");
        f.put("htHome", text((Long) g.get("htHome")));
        f.put("htAway", text((Long) g.get("htAway")));
        f.put("updatedAt", Instant.now().toString());
        return f;
    }

    /** A team's short name (GOAL API's naming, as the live cards show it), else its name. */
    String teamName(Long teamId) {
        return teamId == null ? null : saved.teamName(teamId).orElse(null);
    }

    /**
     * A finished game's score in games, the one place scores are kept (the Football list, the match page, form and the
     * prediction log all read it), as soon as GOAL API's list says it's finished: before Refresh Matches brings it.
     */
    void saveResult(String id, Map<String, Object> f) {
        Long h = JsonMaps.whole(f.get("homeScore")), a = JsonMaps.whole(f.get("awayScore"));
        if (h == null || a == null) {
            return;
        }
        games.game(GameRepository.GOAL, id).ifPresent(game -> saved.finished(game, h, a, JsonMaps.whole(f.get("htHome")), JsonMaps.whole(f.get("htAway"))));
    }

    static String text(Long n) {
        return n == null ? null : String.valueOf(n);
    }

    /** A game by our id (digits: games.id) or by The Odds API's id for it. */
    Optional<Long> gameByAny(String id) {
        if (id != null && id.matches("\\d+")) {
            long g = Long.parseLong(id);
            return games.get(g).map(x -> g);
        }
        return games.game(GameRepository.ODDS, id);
    }

    /** The game (games.id) for our id or an odds event, in a competition GOAL API has; else a message saying why not. */
    long gameOf(String id) {
        long game = gameByAny(id).orElseThrow(() -> new IllegalArgumentException(
                "This game isn't matched to GOAL API's teams yet (Refresh Odds, then try again)."));
        String tournament = tournamentOf(game);
        if (tournament == null || !leagues.containsKey(tournament)) {
            throw new IllegalArgumentException("No GOAL API league for this game's competition.");
        }
        return game;
    }

    /** Our tournament name ("epl") for a game's competition. */
    String tournamentOf(long game) {
        return games.get(game).map(g -> Competitions.tournament(String.valueOf(g.get("competition")))).orElse(null);
    }

    /** GOAL API's listed game for one of our games, or null if it isn't listed (yet). */
    String fixtureOf(long game) {
        return games.sourceId(game, GameRepository.GOAL).filter(kept.fixtures::containsKey).orElse(null);
    }

    /** The Odds API's id for a listed game (through the game both are), or null. */
    String eventId(String fixtureId) {
        return games.game(GameRepository.GOAL, fixtureId).flatMap(games::oddsEvent).orElse(null);
    }

    /** A followed game as the pop-up lists it: {gameId, eventId, tournament, kickoff, home, away}. */
    Optional<Map<String, Object>> followed(long game) {
        return saved.game(game).map(g -> {
            Map<String, Object> w = new LinkedHashMap<>();
            w.put("gameId", game);
            w.put("eventId", games.oddsEvent(game).orElse(null));
            w.put("tournament", Competitions.tournament(g[0]));
            w.put("kickoff", g[1]);
            w.put("home", g[2]);
            w.put("away", g[3]);
            return w;
        });
    }

    /** Our game's GOAL API fixture id: as linked, else from its day's games (1 call); null if GOAL API hasn't it. */
    String goalIdFor(long game) {
        String id = games.sourceId(game, GameRepository.GOAL).orElse(null);
        if (id != null) {
            return id;
        }
        Instant kickoff = games.get(game).map(g -> GoalData.instant(g.get("kickoffAt"))).orElse(null);
        String tournament = tournamentOf(game);
        if (kickoff == null || tournament == null || !leagues.containsKey(tournament)) {
            throw new IllegalArgumentException("No GOAL API league for this game's competition.");
        }
        loadDay(tournament, leagues.get(tournament), LocalDate.ofInstant(kickoff, UK).toString());
        return fixtureOf(game);
    }
}
