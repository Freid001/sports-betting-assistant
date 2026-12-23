package io.github.freid001.sportsbettingassistant.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;

import io.github.clockworkcastle.steward.Priority;
import io.github.clockworkcastle.steward.Steward;
import io.github.freid001.sportsbettingassistant.vendor.theoddsapi.OddsApiAllowance;
import io.github.clockworkcastle.quartermaster.api.Meta;
import io.github.clockworkcastle.quartermaster.repository.Store;
import io.github.freid001.sportsbettingassistant.config.FootballProperties;
import io.github.freid001.sportsbettingassistant.config.OddsApiProperties;
import io.github.freid001.sportsbettingassistant.model.Competitions;
import io.github.freid001.sportsbettingassistant.model.odds.Bookmaker;
import io.github.freid001.sportsbettingassistant.model.odds.Match;
import io.github.freid001.sportsbettingassistant.model.odds.OddsAnswers;
import io.github.freid001.sportsbettingassistant.model.odds.OddsIds;
import io.github.freid001.sportsbettingassistant.model.odds.OddsProvider;
import io.github.freid001.sportsbettingassistant.model.odds.Quota;
import io.github.freid001.sportsbettingassistant.model.odds.SavedOdds;
import io.github.freid001.sportsbettingassistant.repository.GameRepository;
import io.github.freid001.sportsbettingassistant.repository.OddsRepository;

/**
 * The saved odds: Refresh Odds and the free match list ({@link OddsRefresh}), extra markets per match
 * ({@link OddsExtras}), in-play prices at the bet windows ({@link OddsLive}) and reading them for the pages
 * ({@link OddsReads}). This class holds the settings (my tournaments, the bookmakers and their extra markets), checks
 * every input and that odds are on, and hands the work to those parts. Odds come from an {@link OddsProvider} (today
 * The Odds API), in our own records; only a refresh spends credits.
 */
@Service
public class OddsCacheService {

    private static final Pattern SAFE_LIST = Pattern.compile("[a-z0-9_,]*");
    /** Used if odds-api.bookmakers isn't set: Sky Bet and the extra markets it has through The Odds API. */
    private static final Map<String, String> DEFAULT_BOOKMAKERS = Map.of("skybet",
            "alternate_totals,btts,h2h_3_way_h1,halftime_fulltime,player_goal_scorer_anytime,player_first_goal_scorer");
    /** Odds providers call football "soccer"; our tournament keys keep that prefix (e.g. soccer_epl). */
    public static final String FOOTBALL_API_PREFIX = "soccer_";

    private final OddsProvider provider;
    private final OddsRepository odds;
    private final GameRepository games;
    private final List<String> tournaments;
    /** Bookmakers you can pick (odds-api.bookmakers) and the extra markets each offers, in settings order. */
    private final Map<String, List<String>> bookmakerMarkets;
    private final Steward steward;   // the credits: Steward reads every answer's headers (the client is guarded)
    private final OddsRefresh refresh;
    private final OddsExtras extras;
    private final OddsLive live;
    private final OddsReads reads;
    private final Store store;
    private SettingsService settings;   // the Bookmaker's Off: no odds fetched

    @Autowired
    public OddsCacheService(OddsProvider provider, Store store, OddsApiProperties oddsApi, FootballProperties football,
                            OddsRepository odds, GameRepository games, Steward steward) {
        this.provider = provider;
        this.steward = steward;
        this.store = store;
        this.odds = odds;
        this.games = games;
        Map<String, String> books = oddsApi.bookmakers() == null || oddsApi.bookmakers().isEmpty()
                ? DEFAULT_BOOKMAKERS : oddsApi.bookmakers();
        Map<String, List<String>> markets = new LinkedHashMap<>();
        books.forEach((book, list) -> markets.put(OddsIds.safe(book), List.of(checkList(list, "extra markets").split(","))));
        this.bookmakerMarkets = Collections.unmodifiableMap(markets);
        this.tournaments = football.tournaments().stream().map(String::trim).filter(t -> !t.isEmpty())
                .map(t -> FOOTBALL_API_PREFIX + OddsIds.safe(t)).toList();
        this.refresh = new OddsRefresh(provider, store, odds, games);
        this.extras = new OddsExtras(provider, store, odds, steward);
        this.live = new OddsLive(provider, store, odds, steward);
        this.reads = new OddsReads(odds, games);
    }

    /** Tests: odds-api and football from these settings, and the Steward their client is guarded by. */
    public OddsCacheService(OddsProvider provider, Store store, Environment env, Steward steward) {
        this(provider, store, OddsApiProperties.from(env), FootballProperties.from(env), new OddsRepository(store),
                new GameRepository(store), steward);
    }

    @Autowired(required = false)
    public void setSettings(SettingsService settings) {
        this.settings = settings;
    }

    /** Our name for a tournament key, e.g. soccer_uefa_champs_league -> uefa_champs_league. */
    public static String footballName(String sportKey) {
        return sportKey.startsWith(FOOTBALL_API_PREFIX) ? sportKey.substring(FOOTBALL_API_PREFIX.length()) : sportKey;
    }

    // ---------------------------------------------------------------- settings

    /** My tournaments (football.tournaments) less any switched off in Settings' Competitions. */
    public List<String> tournaments() {
        if (settings == null) {
            return tournaments;
        }
        List<String> off = settings.competitionsOff();
        return off.isEmpty() ? tournaments : tournaments.stream().filter(t -> !off.contains(t)).toList();
    }

    /** Every configured tournament (football.tournaments), on or off in Settings. */
    public List<String> allTournaments() {
        return tournaments;
    }

    /** The bookmakers (odds-api.bookmakers) and the extra markets each offers. */
    public Map<String, List<String>> extraMarkets() {
        return bookmakerMarkets;
    }

    /** The extra markets one bookmaker offers; an error for a bookmaker not listed. */
    public List<String> extraMarkets(String bookmaker) {
        List<String> markets = bookmakerMarkets.get(bookmaker);
        if (markets == null) {
            throw new IllegalArgumentException("Pick one of these bookmakers: " + String.join(", ", bookmakerMarkets.keySet()));
        }
        return markets;
    }

    /** The bookmaker picked for the whole app (Sky Bet until another is picked). */
    public String bookmaker() {
        return odds.bookmaker().filter(bookmakerMarkets::containsKey).orElse("skybet");
    }

    /** Picks the bookmaker (one listed in odds-api.bookmakers). */
    public String setBookmaker(String key) {
        if (!bookmakerMarkets.containsKey(key)) {
            throw new IllegalArgumentException("Unknown bookmaker: " + key);
        }
        odds.saveBookmaker(key);
        return key;
    }

    /** Who the odds come from: the provider's name, for an answer's meta. */
    public String source() {
        return provider.name();
    }

    /** An answer's usage: the credits it spent, those left (Steward's count) and when they reset. */
    public Meta.Usage usage(int spent) {
        Steward.Balance b = steward.balance(OddsApiAllowance.NAME);
        return Meta.Usage.of(spent, b.remaining(), b.resetsAt() != null ? b.resetsAt() : provider.resetsAt());
    }

    /** Odds credits left this month, as Steward counts them. */
    public long creditsLeft() {
        return steward.balance(OddsApiAllowance.NAME).remaining();
    }

    /** The allowance now (a free call). */
    public Quota quota() {
        return provider.quota();
    }

    // ---------------------------------------------------------------- Refresh Odds and the free match list

    /** Refreshes every configured tournament that's in season (the others cost nothing). */
    public List<OddsAnswers.Refreshed> refreshAll(String markets, String bookmakers, int days) {
        requireOdds();
        return refresh.refreshAll(tournaments, checkList(markets, "markets"), checkList(bookmakers, "bookmakers"), checkDays(days));
    }

    /** One call for every match in the sport within {@code days}: markets x 1 credit (10 bookmakers are one region). */
    public SavedOdds refresh(String sport, String markets, String bookmakers, int days) {
        requireOdds();
        OddsIds.safe(sport);
        refresh.refresh(sport, checkList(markets, "markets"), checkList(bookmakers, "bookmakers"), checkDays(days));
        return read(sport).orElseThrow();
    }

    /** The matches coming up in my tournaments within {@code days}: free, at most every 30 minutes unless forced. */
    public List<OddsAnswers.Listed> listMatches(int days, boolean force) {
        return refresh.listMatches(tournaments, checkDays(days), force);
    }

    // ---------------------------------------------------------------- saved with each call (OddsSavers, for Steward)

    /** A sport's upcoming matches (no prices), from the free list. */
    public void saveListed(String sport, List<Match> matches) {
        refresh.saveListed(OddsIds.safe(sport), matches);
    }

    /** Matches looked up around a game's kick-off: saved and linked to their games, nothing removed. */
    public void saveEvents(List<Match> matches) {
        store.transaction(() -> matches.forEach(odds::saveEvent));
        games.linkOddsEvents();
    }

    /** One match's extra markets from one bookmaker. */
    public void saveExtraMarkets(String eventId, String bookmaker, List<String> markets, List<Bookmaker> books, int cost) {
        extras.save(OddsIds.safe(eventId), OddsIds.safe(bookmaker), markets, books, cost);
    }

    /** One match's prices at a bet window (nothing back: what's saved is kept, and the call isn't logged). */
    public void saveBetWindow(String eventId, String bookmaker, String point, List<String> markets, List<Bookmaker> books, int cost) {
        live.save(OddsIds.safe(eventId), OddsIds.safe(bookmaker), point, markets, books, cost);
    }

    /** Saves one Refresh Odds of a sport (tests and the refresh itself). */
    public void save(String sport, String fetchedAt, int days, String markets, String bookmakers, Integer cost, List<Match> matches) {
        refresh.save(OddsIds.safe(sport), fetchedAt, days, markets, checkList(bookmakers, "bookmakers"), cost, matches);
    }

    // ---------------------------------------------------------------- extra markets

    /** Every extra market the bookmaker offers, for each saved match within {@code days}. */
    public OddsAnswers.Extras refreshExtras(String sport, int days, String bookmaker) {
        return refreshExtras(sport, days, bookmaker, extraMarkets(bookmaker));
    }

    /** Just the ticked markets (each one the bookmaker offers); only those markets' saved prices are replaced. */
    public OddsAnswers.Extras refreshExtras(String sport, int days, String bookmaker, List<String> markets) {
        return refreshExtras(sport, days, bookmaker, markets, null);
    }

    /** The same, for just the matches with these ids (e.g. ones a favourite team plays in); null means all. */
    public OddsAnswers.Extras refreshExtras(String sport, int days, String bookmaker, List<String> markets,
                                            Collection<String> onlyIds) {
        requireOdds();
        OddsIds.safe(sport);
        if (onlyIds != null) {
            onlyIds.forEach(OddsIds::safe);
        }
        List<String> offered = extraMarkets(bookmaker);
        if (markets == null || markets.isEmpty() || !offered.containsAll(markets)) {
            throw new IllegalArgumentException("Pick one or more of: " + String.join(", ", offered));
        }
        return extras.refresh(sport, checkDays(days), bookmaker, markets, onlyIds);
    }

    /** Which markets each bookmaker in a region has for one match (1 credit): for building the app. */
    public OddsAnswers.MarketsOffered availableMarkets(String sport, String eventId, String regions) {
        return extras.offered(OddsIds.safe(sport), OddsIds.safe(eventId), checkList(regions, "regions"));
    }

    // ---------------------------------------------------------------- in-play prices

    /** In-play prices now: the match result plus the goals, BTTS and Draw No Bet markets the bookmaker offers. */
    public OddsAnswers.Live refreshLive(String sport, String eventId, String bookmaker, String point) {
        return refreshLive(sport, eventId, bookmaker, point, null);
    }

    /** As above, but exactly {@code only} (null: the usual), e.g. what's ticked in Settings. Saved under the point. */
    public OddsAnswers.Live refreshLive(String sport, String eventId, String bookmaker, String point, List<String> only) {
        if (!OddsLive.LIVE_POINTS.contains(point)) {
            throw new IllegalArgumentException("Unknown point in the match: " + point);
        }
        // a bet depends on these now: essential work, which may spend the credits kept for it (OddsApiAllowance)
        return Steward.at(Priority.ESSENTIAL, () -> fetchLive(sport, eventId, bookmaker, point, only, true));
    }

    /** Test: in-play prices for exactly these markets now, not saved under any point. 1 credit per market returned. */
    public OddsAnswers.Live testLive(String sport, String eventId, String bookmaker, List<String> only) {
        return fetchLive(sport, eventId, bookmaker, null, only, false);
    }

    private OddsAnswers.Live fetchLive(String sport, String eventId, String bookmaker, String point, List<String> only, boolean save) {
        requireOdds();
        OddsIds.safe(sport);
        OddsIds.safe(eventId);
        List<String> markets = OddsLive.marketsToAsk(extraMarkets(bookmaker), only);
        return live.fetch(sport, eventId, bookmaker, point, markets, save);
    }

    /** The in-play prices saved for a match, by point in the match (no call). */
    public OddsAnswers.LivePoints live(String eventId, String bookmaker) {
        return live.saved(eventId, bookmaker);
    }

    /** The saved match for a GOAL API game (its fixture id), through the game both are linked to. */
    public Optional<OddsAnswers.EventRef> findEvent(String goalFixtureId) {
        return games.game(GameRepository.GOAL, goalFixtureId)
                .flatMap(games::oddsEvent)
                .flatMap(id -> odds.sportOf(id).map(sport -> new OddsAnswers.EventRef(sport, id)));
    }

    /**
     * As findEvent, but a game with no Odds API id yet (Refresh Odds not run for it) is looked up in The Odds API's
     * events list around its kick-off (free: no credits), each listed match saved and linked to its game as Refresh
     * Odds does, then found. So a bet window fetches a followed game's odds with nothing saved before. Empty if the
     * game or its competition isn't known, or The Odds API doesn't list it.
     */
    public Optional<OddsAnswers.EventRef> findOrListEvent(String goalFixtureId) {
        Optional<OddsAnswers.EventRef> found = findEvent(goalFixtureId);
        if (found.isPresent() || !provider.ready()) {
            return found;
        }
        Optional<Map<String, Object>> game = games.game(GameRepository.GOAL, goalFixtureId).flatMap(games::get);
        String tournament = game.map(g -> Competitions.tournament((String) g.get("competition"))).orElse(null);
        Instant kickoff = game.map(g -> GameRepository.instant((String) g.get("kickoffAt"))).orElse(null);
        if (tournament == null || kickoff == null) {
            return Optional.empty();
        }
        Instant at = kickoff.truncatedTo(ChronoUnit.SECONDS);
        List<Match> listed = provider.listMatches(FOOTBALL_API_PREFIX + tournament, at.minus(2, ChronoUnit.HOURS),
                at.plus(2, ChronoUnit.HOURS)).value();
        if (listed == null || listed.isEmpty()) {
            return Optional.empty();
        }
        return findEvent(goalFixtureId);   // saved and linked by the call (saveEvents)
    }

    // ---------------------------------------------------------------- reading (free)

    /** A sport's saved odds; empty if nothing's saved. */
    public Optional<SavedOdds> read(String sport) {
        return reads.read(OddsIds.safe(sport));
    }

    /** The Football page's games for one of my tournaments, with their saved odds. Empty if there are none. */
    public Optional<SavedOdds> readGames(String sport, int days) {
        return reads.readGames(OddsIds.safe(sport), days);
    }

    /** Whether one of my tournaments has GOAL API games to list. */
    public boolean hasGames(String sport) {
        String code = Competitions.CODES.get(footballName(sport));
        String from = Instant.now().minus(OddsReads.LIST_AFTER_KICKOFF).truncatedTo(ChronoUnit.SECONDS).toString();
        return code != null && odds.hasGames(code, from);
    }

    /** Whether a sport's saved odds have any matches still to kick off. */
    public boolean hasFixtures(String sport) {   // (started games are kept for after the game: not fixtures)
        return !odds.eventIdsBetween(sport, Instant.now().truncatedTo(ChronoUnit.SECONDS).toString(), "9999-12-31T00:00:00Z").isEmpty();
    }

    /** How many matches a sport's saved odds have. */
    public int eventCount(String sport) {
        return odds.eventCount(sport);
    }

    /** Football tournaments (sport keys) that have saved matches (with odds, or just listed). */
    public List<String> cachedSports() {
        return odds.sportsLike(FOOTBALL_API_PREFIX + "%");
    }

    // ---------------------------------------------------------------- checks

    /** Odds are off in Settings (the Bookmaker's Off): nothing that spends credits is asked for. */
    private void requireOdds() {
        if (settings != null && !settings.oddsOn()) {
            throw new IllegalStateException("Odds are off in Settings (Bookmaker: Off), so no odds credits are spent.");
        }
    }

    private static int checkDays(int days) {
        if (days < 1 || days > 60) {
            throw new IllegalArgumentException("days must be between 1 and 60");
        }
        return days;
    }

    private static String checkList(String value, String name) {
        String v = value == null ? "" : value.replaceAll("\\s", "");
        if (v.isEmpty() || !SAFE_LIST.matcher(v).matches()) {
            throw new IllegalArgumentException("Invalid " + name + ": " + value);
        }
        return v;
    }
}
