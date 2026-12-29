# Decisions

Why the Sports Betting Assistant is the way it is. The template's decisions (D1–D18) are in its own
`docs/decisions.md` and apply here too. Add an entry when something is decided. If a decision changes, add a new
entry and mark the old one **Replaced by**.

---

### B1. Read-only, bets placed by hand (Nov 2026)
**Decided:** the app never signs in to a bookmaker or places a bet.
**Why:** it's a research aid. Placing bets stays a deliberate human act, inside the Framework's limits.

### B2. The app follows the Betting Framework Spec (Nov 2026)
**Decided:** value means +5% or better on average. Small-cost bets (35%+ chance, slightly short) are listed apart.
The Framework's avoided markets are never recommended. The Framework is the source, and the app follows it.
**Why:** one set of rules for analysing by hand and in the app.

### B3. Free plans, with every cost shown first (Nov 2026)
**Decided:** The Odds API (500 credits a month) and GOAL API (1,000 calls a day) on free plans. Every refresh shows
what it will spend before it's run. Everything fetched is saved.
**Why:** to stay free, and so the user is never surprised by an empty allowance.

### B4. GOAL API for stats and live, The Odds API for odds (Nov 2026)
**Decided:** GOAL API replaced the earlier stats source (football-data.org) and covers results, tables, squads, head
to head, live stats, commentary and line-ups. The Odds API covers prices.
**Why:** one stats vendor with live data on the free plan.
**Note:** a database from the old source is cleared of its stats once (`BettingSchema` cleanup).

### B5. One bookmaker at a time, prices kept per bookmaker (Nov 2026)
**Decided:** Sky Bet, Betway, Paddy Power or William Hill, picked in Refresh Odds and kept on the server. Each
bookmaker's prices are stored separately. Extra markets are fetched per match, only those ticked and offered.
**Why:** credits are scarce, and asking for a market a bookmaker doesn't offer can empty the whole answer.

### B6. The value check: a cautious blend (Nov 2026, home advantage revised 25 Nov 2026)
**Decided:** the bookmaker's fair chance moved half-way towards a Poisson goals model, capped at 5 points and at a
fifth of the bookmaker's chance. Goalscorers are blended with a position rate worth 10 games. A 25 Nov backtest
added home advantage back when recent games at any venue are used.
**Why:** bookmakers usually know more than a simple model. The cap stops long shots looking like big value.
**Check:** the prediction log and Model Accuracy compare our chances with the bookmaker's over time.

### B7. Work out what we can from saved data (Nov 2026)
**Decided:** league tables (and form) are worked out from saved results, not fetched. Squads only for teams playing
within 2 weeks. Head to head kept a week.
**Why:** fewer calls, and the same answer whatever the vendor sends.

### B8. Live: estimated xG, refresh only what changed (Nov 2026)
**Decided:** xG is estimated from shot counts (0.12 inside the box, 0.035 outside, 0.76 per penalty), because GOAL API
has none. Live refreshing pauses below 50 calls left. Only the feed behind a change is read again. Line-ups are
fetched once, when asked.
**Why:** a full matchday must fit in 1,000 calls.

### B9. Our own data model, vendors as adapters (2 Dec 2026)
**Decided:** see the template's D14. In this app: our football records, capability ports, and adapters for The Odds
API and GOAL API. Order: Odds, then Stats, then Live with `LiveService` split.
**Status:** planned.

### B10. Built on the template, laid out by role (30 Nov – 3 Dec 2026)
**Decided:** Setup, Settings, storage, keys, themes, the UI kit and desktop start come from the template. This repo
holds only the betting parts, in `config`, `controller`, `service`, `repository`, `model` and `vendor/<name>`. The
BBC is a scraper (`vendor/bbc/BbcScraper`), kept under `vendor/` because it's an outside source like an API.
**Why:** one base for every app, and the same shape everywhere.

### B11. Specs per feature, written as built (3 Dec 2026)
**Decided:** the specs hold one capability each, with checkable requirements and the tests that check them.
`CLAUDE.md` holds the working rules. The Betting Framework Spec stays the source of the betting rules.
**Why:** an AI writes much of the code, so the rules and requirements must be where every session reads them.

### B12. OpenSpec for specs (3 Dec 2026)
**Decided:** as the template's D19: live specs in `openspec/specs/`, changes in `openspec/changes/`. Model v3 is the first
change (`value-check-model-v3`), archived once `.\run test` is green and the backtest is done.
**Replaces:** the Spec Kit set-up and the flat `specs/*.md` files from earlier the same day.

### B13. Value check model v3: Shin's margin, a weighted year of games (3 Dec 2026)
**Decided:** the bookmaker's margin comes off by Shin's method (more from long shots); the goals model uses every
finished game in the year before kick-off, weighted e^(−0.0065 × days) (the Dixon–Coles decay); confidence counts
the games used; History fetches last season once, on request, with its cost shown first.
**Why:** v2's even margin split made long shots look like Great Value, and its last-10 window threw data away and
capped confidence at Medium. **Checked:** on 251 replayed games v3 was no worse than v2 (log loss 1.0528 v 1.0538),
the condition for keeping it (`tools/backtest-model.py`).
**Rejected for now:** a full Dixon–Coles fit (attack/defence ratings per team), until there's more than a season of
data and saved odds to judge it against.


### B14. Small classes, and Live Stats' one lock (3 Dec 2026)
**Decided:** no main class over 600 lines (`ClassSizeTest`; the big ones still to split are listed and may only
shrink). `LiveService` (1,472 lines, six jobs) was split into `LiveState`, `LiveFixtures`, `LiveFollowing`,
`LiveTimeline`, `LiveCommentary` and `LiveRefresher`, with `LiveService` (581) as the one entry point. It keeps **one
lock**: its public methods are `synchronized`, and the parts are only called from inside them.
**Why:** most live bugs lived in that one class, and one change kept breaking another. One lock keeps the old
behaviour exactly; finer locks would need their own proof. **Next on the list:** `FootballRepository`,
`OddsCacheService`, `GoalStats`.

### B15. All SQL through JdbcClient, in repositories (3 Dec 2026)
**Decided:** the repositories run SQL with Spring's `JdbcClient` (`db.sql(...)`) over the template's data source, so
it joins `store.transaction` and follows a moved database file. A small `Sql` helper keeps values stored exactly as
before (true/false as 1/0, times as ISO-8601 text; moved into Quartermaster in 0.3.0). `SqlPlacementTest` keeps SQL in `repository/` and the old
`store.update / query / first` out. **Why:** one way to run SQL instead of two, and the template can now drop its
deprecated helpers. **Left for later:** rows as records, with the vendor-model change.

### B16. Odds in our own records, The Odds API as an adapter (3 Dec 2026)
**Decided:** odds come through an `OddsProvider` port in `model/odds` and are held, saved and served as our records:
`Match` (kick-off in ISO-8601 UTC), `Bookmaker`, `Market`, `Price` (decimal odds above 1; anything else is left
out). `vendor/theoddsapi/TheOddsApiOdds` is the only code that knows The Odds API's paths, field names and quota
headers; a refusal is an `OddsRefused` (an `IllegalStateException`, so a page gets a 503 saying why). The pages read
our names (`kickoffAt`, `homeName`, `awayName`, `sportKey`, `competitionName`, `prices`, `updatedAt`,
`extrasFetchedAt`); `game_id` and the team ids kept their names (until B19). `VendorBoundaryTest` keeps the vendor's names out
of the rest of the Java and the page scripts. `OddsCacheService` became a small front with four parts (refresh,
extra markets, live, reads), like LiveService (B14). The odds tables keep their columns, so no migration.
**Why:** B9 and the template's D14 (our own model, vendors as adapters); odds first as the smallest model.
**Next:** stats (`own-data-model-stats`), then live.

### B17. Every class under 600 lines (3 Dec 2026)
**Done:** the last big classes were split like LiveService (B14): a front keeping its public methods, with
package-private parts. `FootballRepository` (768 lines, now 526): `SquadTables`, `HeadToHeadTables`,
`StandingsTables`. `GoalStats` (655, now 458): `GoalShapes` (reading GOAL API's answers) and `GoalPlayers` (squads,
players found by name). `ClassSizeTest`'s still-to-split list is empty, so any class over 600 lines now fails the
build. **Why:** small classes are easier to read and change, for people and for Claude.

### B18. Page scripts under 600 lines too (3 Dec 2026)
**Done:** a regression test fails any page script over 600 lines, as `ClassSizeTest` does for Java. Split without
changing behaviour, each new part loaded just before the script that uses it: `value-check.js` (768 lines, now 507)
gave `value-check-card.js` (the card and badges) and `prediction-log.js` (the log and accuracy report), both adding
to `ValueCheck`; `live.js` (884, now 557) gave `live-reading.js` (checklist, bet windows, momentum),
`live-post-match.js` (Post-Match Analysis) and `live-events.js` (the game's events); `match-prediction.js` (627,
now 592) gave `match-windows.js` (bet-window predictions). Also: a test for Settings' Odds API key check, which B16
changed without one.

### B19. Answers in Quartermaster's format (3 Dec 2026)
**Decided:** the app's API answers like Quartermaster's (its D21): `{"data": ..., "meta": ...}` in camelCase, a list
in `data.items`, errors as Problem Details. Part 1 of the `api-answers` change moved the odds, football, settings,
favourites, predictions, capabilities and debug endpoints: odds answers carry `meta.source`, `meta.asOf` (when
fetched) and `meta.usage` (credits spent, left and when they reset on the 1st), and extra markets that stopped
early say why in `meta.warnings`. `game_id`, `home_team_id` and `away_team_id` are now `gameId`, `homeTeamId` and
`awayTeamId`. The prediction log comes a page at a time (`pageIndex` from 1, up to 500 a page); the pages read every
page (`Football.allItems`). Settings' Refresh Odds options are a record (`RefreshOptions`). `ApiDocsTest` fails any
`/api` URL not answering `ApiAnswer`, except the Stats and Live Stats ones still to move (parts 2 and 3), a list that
only shrinks. **Why:** one shape for every answer, documented in the API file; vendor shapes go with parts 2 and 3.

### B20. Stats answers are records, with the names the pages read (3 Dec 2026)
**Decided:** part 2 of `api-answers`: the stats endpoints answer records (`model/stats/StatsAnswers`: matches,
tables, scorers, squads, head to head, crests; `StatsRefreshService.Estimate`), read by the repositories straight from
the rows instead of written as JSON. The field names are the ones the match page has always read (football-data.org's
`utcDate`, `homeTeam`, `score.fullTime`, `playedGames`...), kept rather than renamed to the odds names (`kickoffAt`,
`homeName`), so the page scripts barely changed: a list is now in `data.items`, and nothing saved is a 404 Problem
Detail. **Why:** typed, documented answers now at low risk; renaming can follow one field at a time.

### B21. Live Stats in the format now, its records later (3 Dec 2026)
**Decided:** part 3 of `api-answers` is split. Now: the 14 Live Stats endpoints answer `{"data": ...}`, take typed
bodies (`Track`, `PostMatch`) and give Problem Details (404 unknown game, 409 line-ups too early, 503 GOAL API down),
so every `/api` URL is in the format and `ApiDocsTest`'s still-to-move list is empty. The data is still
`LiveService`'s maps (around 2,000 lines of live code build them); making them records is its own change
(`live-records`), done a family of endpoints at a time with the live page's scripts. **Why:** one format everywhere
straight away, without a risky rewrite of the live code in one go.

### B22. Quartermaster's Json out: vendor JSON through Jackson (3 Dec 2026)
**Decided:** the app no longer uses Quartermaster's `Json` (deprecated in 0.3.0, removed in 0.4.0, its D21). The
vendor answers still read as maps (GOAL API's, The Odds API's errors) go through `json/JsonMaps`: Jackson (Spring's)
parses and writes, whole numbers as `Long` as before, and the same never-throwing readers (`text`, `map`, `maps`,
`number`, `yes`). **Why:** official tools first (D20); the readers are what's left of our own, and they go when the
vendors' answers are read into records (B21's `live-records`, then the stats adapters).

### B23. Live Stats answers are records (3 Dec 2026)
**Done:** `live-records` (B21's second half), a group at a time, each green: line-ups, highlights and BBC coverage;
commentary; the followed games (`LiveState`, `LiveFixture`); a game's live stats, snapshots and timeline
(`LiveMatch`); post-match. All in `model/live/LiveAnswers`, built from the live code's saved maps where it answers
(`LiveService`, `LiveRecords`), with the JSON the pages read (a part that doesn't apply is left out). GOAL API's
values that come as text stay text; the few that vary between a fresh answer and a saved one (a stat row's values,
xG, the score at a snapshot) are `Object`, documented. `ApiDocsTest` now also refuses an answer whose data is a
`Map<String, Object>`. **Why:** every answer's shape documented and checked; the maps inside the live code can go
later, one part at a time.

### B24. Onto Steward: priorities, one learnt cost, Show API Costs (4 Dec 2026)
**Decided:** the app keeps count with Steward (`move-onto-steward`), which comes with Quartermaster. Two allowances in
their vendor folders (GOAL API 1,000 a day, `goal-api.reserve-calls` spare; The Odds API 500 a month, 20 spare), each
client guarded, the API's own count winning. Only two priorities matter: bet-window odds are essential (they may spend
the spare credits), History is optional (it stops at 20%); the rest is normal. Only the live refresh is learnt (a
Steward run under its settings, commentary included); Refresh Matches and Refresh Odds keep their exact sums. Following
a game checks a whole match fits first; the live state answers `matchCost` instead of a separate `/api/costs`. Show
API Costs is a user setting (off), not a debug tool. **Why:** one count, from the APIs themselves; the live game is
the one cost that can't be known in advance and the one that mustn't run out half way. What learning does (estimates
only, never a setting) is written up in `docs/api-calls.md`.


### B25. Odds after kick-off: kept, and never fetched after the game (5 Dec 2026)
**Decided:** a followed game's bet windows (30', HT, 60', 80') fetch the ticked markets live (extras included, whatever
the Favourites) with no Refresh Odds needed first: a game with no Odds API id is found in The Odds API's free events
list at its first window. A match that has kicked off keeps its saved odds when a later Refresh Odds no longer lists it;
only one dropped before its kick-off (called off) is removed. Post-Match fetches no odds: the match page shows the
pre-match odds and whatever bet-window odds were saved while it was followed. A followed game's line-ups are read once
at its first refresh in play. **Why:** odds are only worth having while a bet can still be placed, and what was saved
then is the record a review needs; deleting it the moment a game starts lost both.

### B26. Every cost from Steward (6 Dec 2026)
**Decided:** replaces B24's "Refresh Matches and Refresh Odds keep their exact sums". The app counts only what it
knows (units: competitions due, squads due, ticked markets and feeds) and declares its work as Steward actions; every
cost, choice and badge the user sees is Steward's, through Quartermaster's offers (D23, `UI.offer`, cost badges).
Refresh Matches is a Steward plan with What Fits (Steward 0.3.1); ▶ follow is Steward's learnt refresh × a match's refreshes (not room(...), which would price a match as one learnt refresh). Cost lines read
number first: Steward's "up to 75 calls" shows as "75 calls (max)". The Odds API's 401 isn't read as "out of credits"
(it may be a bad key): its "0 left" headers stop calls instead. Squads are fetched again only after the team has
played. Runs stay on the live refresh only, and only it is learnt. **Why:** a pop-up, its badge, Settings and a
refusal must agree, and four ways of adding up a cost didn't.

### B27. Refresh Matches runs its own list of calls (6 Dec 2026)
**Decided:** one list of Refresh Matches' calls (`StatsRefreshService.plan`, `RefreshPlan`) is what the estimate counts,
what Settings' breakdowns show (the template's `ActionBreakdown`, D24) and what a refresh makes; each part runs as its
Steward action, each call at its part's priority. **Why:** the estimate and the run were two copies of the same
reasoning and had drifted (top scorer re-reads were made but not counted); a breakdown would have been a third. Running
each part as its action lets Steward say when a part costs far more or less than declared. **Exit:** if a second app
needs What Fits to name the exact calls it keeps, the list moves into an itemised Steward plan (D24's exit).
**Steward's breakdowns (6 Dec 2026):** the lists are Steward 0.4 `Breakdown` beans (each call due or not, and why not),
and the Odds API's rows have them too (`OddsBreakdowns`, from Settings and saved games).

### B28. Refresh Matches on Steward's endpoints; odds stay as they are (16 Dec 2026)

GOAL API's Refresh Matches calls are Steward endpoints (`GoalEndpoints`, made by `GoalCalls`, saved by `GoalStats`):
Steward decides what's due and fetches it, and the app only says when games end. `GameEnds` publishes `GameFinished`
(and `NewSeason` on 1 July) from the saved fixtures before each refresh and estimate; results, tables, top scorers and
squads are `@StaleOn(GameFinished)`, fixtures `@StaleAfter("6h")`, teams `@StaleOn(NewSeason)`. The app's own due
checks are gone (B27's list keeps only the order and counts the estimate needs), and Settings' pop-ups are Steward's
calls lists in the app's words (`@Describe(notDue)`, `GoalCallNames`). On first start `FetchLogCarryOver` copies the
app's own refresh times into Steward's fetch log, so the move cost no extra calls. Fetches stay manual: fetching
straight away when a game ends (`now = true`) would spend calls without showing the cost first, so it waits for a
setting of its own (ideas backlog). **The Odds API (odds-endpoints, same day):** its calls are Steward endpoints too
(`OddsEndpoints`, made by `OddsCalls` under the `TheOddsApiOdds` adapter, priced per market, the lists free; match odds
by days ahead, so Steward's fetch log keeps one row per competition and settings). Nothing goes stale by age: prices are
always fetched fresh. Its Settings rows stay the app's own preview (`OddsBreakdowns`), because the page chooses what
Refresh Odds and Refresh Markets fetch when pressed; once that choice moves to the server, they can be Steward's calls
lists (written calls and `@ForEach` items, added to Steward for it, are ready).

### B29. Every action a class; no code in Steward's annotations (16 Dec 2026)

The app declared its Steward work three ways (`Action.of` constants in `BettingActions`, two action classes, the
endpoint interfaces), and the endpoints held code as text (`@SaveWith("@goalStats.saveFixtures(#league, #response)")`).
Now every action is a record in `model/actions/` (`Squads`, `BetWindow`, `LiveRefresh`...) with its API, cost, priority
and "up to" as annotations; `LiveRefresh` works its cost out (2 a game, 3 with commentary). The endpoints name classes
(`@ForEach(RefreshLists.Mine.class)`, `@Pages(until = GoalStats.ResultsDone.class)`), show their cost (`@Cost(1)` on
`GoalEndpoints`; `@CostEach String markets` on the odds calls), and `GoalCalls` saves with `Endpoints.save(...)`.
`BettingActions` and `BettingActionBeans` went; `StewardRulesTest` keeps expressions and `Action.of` out. Four names
changed to their class's kebab case ("extra markets" → "extra-markets", "bet window", "live refresh", "live odds test"):
Steward re-learns live refresh's real cost within a few refreshes rather than the app copying rows in Steward's tables.

### B30. Refresh Odds decided on the server; its rows are Steward's calls lists (17 Dec 2026)

B28 left Settings' Odds API rows as the app's own preview because the Football page chose what Refresh Odds fetched.
The choices were already saved settings, so the server now decides (`OddsPlan`): the page sends only the choice picked
(match result, What Fits' number of matches), and `POST /api/football/refresh-odds` runs the same lists the rows show.
The rows are Steward's calls lists of `OddsEndpoints` (written calls, listed `as` the actions), so they read one call
per favourite's match with its markets ("2 credits"), as The Odds API bills it, not a line per market. Out-of-season
competitions aren't listed (they cost nothing). `OddsBreakdowns` went; `GoalCallNames` became `ApiCallNames` (it names
The Odds API's values too). Post-Match and Look for Highlights now run as Steward actions (held, refused, learnt).

Same day, tidied: `FetchLogCarryOver` went (it had run, once, on the real database); the old `/api/football/refresh`
and `/refresh-markets` went (the page uses `/refresh-odds`); Fetch Line-Ups runs as its own action (`Lineups`).

### B31. Every cost in Settings from Steward (17 Dec 2026)

Settings worked its costs out itself (2 × competitions on, a credit a ticked market, "2 calls per refresh") and only
asked Steward to word the totals, so the page knew both APIs' prices and its rows could disagree with the lists they
open. Now the rows are Steward's calls lists' totals and every note is Steward's price of that action from the values
the toggle stands for (Steward 0.12: prices from fields, each call's own cost). `Odds`, `ExtraMarkets` and `BetWindow`
take their `markets` (`@CostEach`) so Steward can price them. The Refresh Odds pop-up uses the same totals; What Fits is
sent as credits. A regression test keeps prices out of `settings-page.js`.

Same night: Post-Match's parts are action classes (`PostMatchStats`, `PostMatchEvents`, `PostMatchCommentary`) and
`PostMatch(lookup, events, commentary)` costs them added up, so its pop-up and badge are Steward's prices; Show API
Costs badges ask `/price` with the button's fields (the template's change).

### B32. The Odds API key is optional (17 Dec 2026)

Stats, predictions, live and post-match need only GOAL API; odds, markets and the value check are extras. So The
Odds API's `ApiKey` is optional (the template's D26): Setup finishes with the GOAL key alone, Settings shows GOAL API
"Required" and The Odds API "Optional", and without the key odds behave as with the Bookmaker's Off, saying "Add a
key for The Odds API in Settings to get odds". No Odds API call is made without a key (the client answers 503 itself),
and saved odds are kept.

### B33. Refresh costs from Steward's own lists (17 Dec 2026)

Refresh Matches, Refresh Odds and Settings no longer hand Steward counts: each part is priced from its own calls list
(Steward's `price-calls-lists`), the app saying only which competitions and teams (its `@ForEach` values). Two things
the app knew had to reach Steward for the lists to match its estimate: before any fixtures are saved, squads are at
most every club in my competitions (`TeamsPlayingSoon.atMost`); and a season already saved needs only the newest page
of results (`@Pages(expect = GoalStats.ResultsPages)`). A test checks the lists against the estimate before, during
and after a refresh.

B33 again (17 Dec): the extra-markets list counted only games already matched to an Odds API event, which happens
when Refresh Odds fetches the match result. On a fresh install, or with no recent refresh, it read 0, and the first
Refresh Odds gave extra markets no credits, so it skipped them. Favourites' unmatched games are now listed too ("up
to", at their markets' price).

### B34. Steward's one estimate (18 Dec 2026)
With Steward 0.13 the pages ask Steward's estimate (`/api/allowances/estimate`, `.../actions/{action}/estimate`), whose
choices say `affordable` (was `fits`); `LiveCosts` reads a refresh's likely cost from `steward.estimate(...).likely()`.
Action classes use `@Priority(OPTIONAL)` and `@AtMost`. The app's own refresh estimate is `RefreshEstimate`, so the API
description doesn't mix it up with Steward's `Estimate` (`SchemaNamesTest`).

### B35. The rest of GOAL API as Steward endpoints (18 Dec 2026)
History, head to head, line-ups and highlights are `GoalEndpoints` methods like the refresh calls, so Steward's fetch
log, not the app's own marks, says when each is due: History on `@StaleOn(NewSeason)`, head to head `@StaleAfter("7d")`,
line-ups and highlights `@StaleAfter("forever")` with savers (`GoalSavers`) that say "not saved" until something is
found. What was saved before is carried into the fetch log the first time it's looked at (`endpoints.fetched`, which
writes only when nothing is logged), so nothing is fetched twice. History's run still goes league by league, priced from
Steward's calls list, so it can stop before the live reserve. Live refreshes stay the app's own calls (out of scope).

### B36. Steward 0.14's clearer names (18 Dec 2026)
The app reads and carries over through one handle per call (`endpoints.call(GoalEndpoints::headToHead, id).read(...)`,
`.fetchedBefore(at)`), marks staleness with `@Stale(after = ..., on = ...)`, and its page rules and savers take the call
(`call.text("league")`) instead of records that copied each method's parameters. Tests that need optional work use
`Steward.forTests(...)`. Nothing the app does changed.

### B37. Steward 0.15's names (19 Dec 2026)
Steward 0.15 gives each name one meaning: the app's tests tell Steward the API's count through `steward.hooks().said(...)`;
rules and savers read a call's values from `StewardEndpoints.Args`; Refresh Matches fetches each planned call with
`endpoints.call(...).fetch()` and reads what's due from `calls(m).due()` handles; History and bet windows run at
`@RunsAt(...)`. Nothing the app does changed.

### B38. Old code removed (19 Dec 2026)
Removed once the database in use showed nothing needed it: the History carry-over (no History was fetched before it was
a Steward endpoint), the head-to-head carry-over (at most 2 head-to-heads still inside their week), the clean-ups of
version 0–1 databases (the database and its backups are at versions 8–10; the upgrade steps from version 2 on stay, so a
backup can still be restored), and Refresh Matches' `players` option (looking top scorers up by name: no longer
done, so it changed nothing). Steward's fetch log is the one record of what was fetched.

### B39. Live Stats through Steward's endpoints (19 Dec 2026)
Live Stats' seven kinds of GOAL API call (today's games, a day's scores, match stats, goals, cards, subs, commentary) are
`GoalEndpoints` calls: Steward checks, counts, saves and logs them like every other GOAL API call, and nothing outside
`vendor/goalapi` calls GOAL API itself (only Settings' Test Key). One saver (`GoalSavers.Live`) hands each answer back
to the live part that asked, which keeps it as before: the same answer is kept differently by a live refresh and by
Post-Match. Steward is told when each is due through `GoalStaleness` → `LiveService.staleAfter`, from the clocks the
refresh keeps; the refresh applies the same rules before each call, as Steward counts a call it has never fetched as due
whatever its policy says. It needed one Steward fix: a run inside another (an endpoint call inside a live refresh) now
counts towards both, so a refresh still learns what it costs. What Live Stats shows, calls and costs is unchanged.

### B40. The Odds API saved through Steward (23 Dec 2026)

Every Odds API response is saved by a Steward saver (`OddsSavers`, one per endpoint) with its fetch, and logged, as
GOAL API's are; the services only read what came back. A match's extra markets and its bet-window odds are separate
endpoints (`extraMarkets`, `betWindow` with its window), so Steward lists and logs them apart. Prices stay always fresh
(`@Stale(after = "0s")`: every Refresh Odds buys new ones, as the user chose). The free list of upcoming matches
(`upcoming`) is due every 30 minutes by Steward's fetch log, not an in-memory timer, so a restart doesn't list them
again early; a competition that couldn't be listed is tried again next time. Fixed on the way: a Refresh Odds answer
with no matches no longer removes the matches not started yet. Model unchanged.

### B41. Code review fixes (29 Dec 2026)

A review of the whole app against Steward and the template's rules. Every API call goes through Steward's endpoints
(only `GoalCalls` and `OddsCalls` send requests, `ThroughStewardTest`), and every answer is saved one way, by its
endpoint's saver. Team crests come through the `teams` call; the dead scorer search is gone. Logs name a failure by its
API and status or its type, never its message (it can hold a response body or SQL). Steward is always there: the
services take it, so tests run the app's path. Each plan's calls and credits are settings (`goal-api.daily-calls`,
`odds-api.monthly-credits`, `odds-api.reserve-credits`). Kept as they are, on purpose: the markets list isn't saved (a
developer's test call no page makes); the match page's one-line forwarders are late-bound because match-page.js loads
last; the bet window's priority stays on its run, as the same endpoint is the test call, which mustn't use the reserve.

