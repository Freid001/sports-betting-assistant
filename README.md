# Sports Betting Assistant

A personal web app for betting research. It compares **Sky Bet's odds** with chances worked out from
**team stats**, shows which prices look like value, and follows **live match stats** during games.

It is **read-only**: it never logs into a bookmaker and never places bets. Bets are placed by hand.
It follows the "Betting Framework Spec" (kept in the Claude project *Gambling*). What it must do is in
[`openspec/specs`](openspec/specs), one folder per capability (work in progress in [`openspec/changes`](openspec/changes)); why it's built this way is in [`docs/decisions.md`](docs/decisions.md); the
rules for working on it (people or AI) are in [`CLAUDE.md`](CLAUDE.md).

Built on the **[Quartermaster](https://github.com/clockworkcastle/quartermaster)**, which gives it its
Setup and Settings pages, storage (one SQLite file you choose), API keys, themes, UI kit and desktop start. This repo
holds only the betting parts.

> Gamble responsibly. Value verdicts are estimates, not guarantees: a good price still loses often,
> especially on long shots. Not financial advice. UK help: [GamCare](https://www.gamcare.org.uk) · 0808 8020 133.

---

## What it does

**Football page** (`/football`)
- Upcoming matches in your tournaments (Premier League, Champions League, Nations League, Euros, World Cup),
  one card per day, with club crests or national flags.
- Sky Bet odds as UK fractions in coloured badges (green = likely, red = long shot). Enter a stake
  (or use £5 / £10 / £20 / £50) to see returns instead.
- **Pick** column: for each match, the outcome that is reasonably likely (35%+) *and* at least a fair price,
  or "No Value".
- **★ Favourites**: pick your clubs and countries once; their matches get a ★ and can be filtered.
- **Live Stats**: tick today's games to follow; their score and minute show as *LIVE 23' 1–0*.
- **Guide** explains the badges and verdicts.

**Match page** (`/football/match/{id}`)
- **Best Bets**: the value outcomes from every market, best first (or "No Bet"), optional small bets (fair price,
  35%+ chance), plus expected goals, confidence and the bookmaker's margin.
- **Markets**: every priced market for the picked bookmaker, each outcome once with **Odds · Chance · Verdict**,
  sorted by verdict, then chance, then the bigger odds. Related markets share a table with a Type column
  (**Result**: FT / HT / HT & FT; **Goalscorer**: First / Anytime, with each player's team and position). Long
  markets show the top 5, with "Show all" in a pop-up.
- Chance tags: Very Likely, Likely, Toss Up, Outsider, Long Shot, Moonshot. Price verdicts: Great / Good /
  Possible Value, Fair Price, Small Cost, Poor Price; "–" where the Value check can't price an outcome.
- Form and league position, goals profile, head to head and key players.
- **Live Match Stats** for followed games: shots, on target, xG (estimated), dangerous attacks, corners,
  possession, cards, and players' shots on target.

**Horse Racing** is a placeholder for now.

## Getting started

Requires **Java 25+** and **Maven 3.8+**. Node.js 22+ is only needed to run the JavaScript tests.

0. **Install the template** it's built on, once (and again after changing it):
   ```bash
   git clone https://github.com/clockworkcastle/quartermaster java-local-app-template
   cd java-local-app-template && mvn install
   ```
1. **Get free API keys** (see [Data sources](#data-sources-and-limits)): [GOAL API](https://goal-api.com) (required)
   and, for odds and markets, [The Odds API](https://the-odds-api.com) (optional: without it the app works with odds
   off, and you can add the key in Settings later).
2. **Paste them in Setup** once the app is running (step 3): it asks where to keep your data (a `.db` file, e.g. in
   Documents), then for the two keys. They're saved in that local database, never in a file that could go to GitHub.
3. **Run it**:
   ```bash
   mvn spring-boot:run
   ```
   Use `mvn clean spring-boot:run` after Java or config changes (the app shows a green *Restart needed*
   pop-up when it spots them). Page and script changes only need a browser refresh.
4. Open **http://sportsbetting.localhost:8517** (or http://localhost:8517), then click **Refresh Odds** and **Refresh Matches** once to fill the pages.

## Run it as a desktop program (Windows)

**Just the jar** (needs Java 25+ installed):

```bat
mvn package
```

makes `target\Sports Betting Assistant.jar`. Double-click it (or copy it anywhere first). A .jar always shows Java's
icon; for your own icon on the desktop make a shortcut to it and pick `packaging\icon.ico` in its Properties.

**The Windows program** (its own icon, its own Java: nothing else needed to run it):

```bat
mvn package -Pwindows
```

makes `target\dist\Sports Betting Assistant\Sports Betting Assistant.exe` (copy the whole folder).

**An installer** (adds a desktop shortcut and a Start menu entry, for your user only, no admin; a newer one replaces
the old version). Needs the [WiX Toolset](https://wixtoolset.org) on the PATH:

```bat
mvn package -Pinstaller
```

makes `target\dist\Sports Betting Assistant-1.0.0.msi` (the version is `app.version` in `pom.xml`).

All three are built by the template's parent POM (`quartermaster-parent`, installed by `mvn install` in the
template's folder) with the JDK's own `jpackage`: this app's `pom.xml` only sets its name, version, installer id and
icon.

Started any of these ways, it opens your browser at http://sportsbetting.localhost:8517 and puts an icon by the clock: **Open** to
open the browser again, **Quit** to stop it. Starting it again while it's running just opens the browser. There's
no console window, so its log goes to `%USERPROFILE%\.freid001\sports-betting-assistant\app.log`. Your data stays in the
database chosen on the Settings page. `mvn spring-boot:run` still runs it the usual way (no browser, no icon).
Add `-DskipTests` to any of these to build without running the tests. Stop a running `mvn spring-boot:run` first:
building clears `target`.

## Data sources and limits

All three are on their free plans. The pop-ups for **Refresh Odds**, **Refresh Matches** and **Live Stats**
show the plan, calls left, limit and reset time before anything is spent. Every call, what it costs, how it's counted
and what's learnt: [docs/api-calls.md](docs/api-calls.md).

| Source | Used for | Free plan | What uses calls |
|---|---|---|---|
| [The Odds API](https://the-odds-api.com/liveapi/guides/v4/) | Sky Bet, Betway, Paddy Power or William Hill odds | 500 credits / month | **Refresh Odds**: about 2 credits per tournament with fixtures (match result for every match; others are skipped for free). **Extra markets** (a tick box per market, each showing its cost): one request per match, up to 1 credit per ticked market per match |
| [GOAL API](https://goal-api.com) | Results, tables, form, scorers, squads, head to head, badges; live scores and match stats | 1,000 calls / day | **Refresh Matches**: about 6 calls per tournament with fixtures, about 3 per domestic league its clubs play in, and 1 per squad (teams playing within 2 weeks, kept for a month); head to head: 1 call the first time a match is opened. Live: 1 call per tournament a day, then every 5 minutes 1 per followed game while it's on |

Notes:
- **Our own odds model**: The Odds API is one adapter (`vendor/theoddsapi/TheOddsApiOdds`) behind an `OddsProvider`.
  The rest of the app, its tables and its pages use our records (`Match`, `Bookmaker`, `Market`, `Price`: kick-offs
  in ISO-8601 UTC, decimal odds above 1), so another odds source would be a new adapter. `GET /api/capabilities`
  says which capabilities have a provider and whether it's ready.
- **Odds are saved by Steward:** each Odds API response is saved with its fetch and logged (Settings' usage boxes list
  them). Prices are always fetched fresh; the free list of upcoming matches is asked at most every 30 minutes, even
  across restarts. A refused call, or a refresh with no matches, keeps the odds already saved.
- **Bookmaker**: Refresh Odds starts with a Bookmaker switch: Sky Bet, Betway, Paddy Power or William Hill. It picks whose match result and extra markets are
  fetched, and whose odds the Football page, match pages and Value Check show from then on. Each bookmaker's
  prices are saved separately, so switching never overwrites the other's.
- **Extra markets** are only available one match at a time, and each bookmaker offers different ones through The
  Odds API (set in `odds-api.bookmakers`). Sky Bet: goals lines, BTTS, first-half result, half-time/full-time,
  anytime and first goalscorer. Betway also has double chance, draw no bet, team goals, correct score, corners,
  cards and player shots on target. Paddy Power has corners and shots on target; William Hill has draw no bet,
  shots on target and score-or-assist. Markets the picked bookmaker doesn't offer are greyed out; only offered ones
  are asked for (asking for one it doesn't have can make the whole answer come back empty).
- Each market is its own tick box with "up to N credits", plus a running total. A switch above them picks the
  matches: **Off**, **★ Favourites' matches** (a starred team playing) or **All matches**, which sets N. You only pay
  for markets that come back; it uses every credit left and stops when there are none, and a normal Refresh Odds keeps them
  (only the match result is replaced). Choices are remembered.
- Ticking a 3pm game in the morning costs nothing until two minutes before kick-off.
- Live refreshing pauses at the 50 GOAL API calls kept spare (`goal-api.reserve-calls`). Following a game first checks
  a whole match fits today ("A full match needs about 72 GOAL API calls, 40 left today"); the ▶ button says how many
  more fit. Bet-window odds may use the 20 Odds API credits kept for them; nothing else may.
- Every GOAL API call, live ones included, goes through Steward, which counts it, saves the answer and notes when it
  was made; each live refresh is learnt as one run with all its calls in it.
- **Show API Costs** (Settings › General, off by default) puts a small badge on each button that spends calls.
- **What a cost is made of:** in Settings' usage boxes, click a cost (GOAL API: teams, squads, fixtures, results; The
  Odds API: match result, extra markets, bet window) to see every call or credit behind it, what each is for, which are
  due now (and why the others aren't), and the order What Fits keeps them in. Opening it costs nothing.
- GOAL API has no xG, so xG is **estimated** from shot counts: 0.12 per shot inside the box,
  0.035 per shot outside, 0.76 per penalty.
- Live Stats only refresh while the app is running.
- **History** (a tick box in Refresh Matches, off unless ticked): reads each league's results back to the start of
  last season, so the model has a full year of games. It costs up to 15 calls a league, once (a league already done
  costs 0), shows each league's calls before anything runs, and won't start a league it can't finish while more
  than 20% of the day's calls are left (it's optional work).

## How the value check works

1. **The bookmaker's fair chance**: the odds with the margin removed by **Shin's method**, which takes more of the
   margin off long shots (bookmakers price those least generously), so a 15.0 outsider no longer looks like big value.
2. **Goals model**: a Poisson model from **every finished game in the year before kick-off**, recent ones counting
   most (a game's weight halves about every 107 days): the home side's home games and the away side's away games,
   or any venue if either has fewer than 5. **Confidence** counts the games used for the side with fewer
   (20+ Very High, 12+ High, 8+ Medium, 4+ Low). The match page's Goals profile still shows the last 10.
3. **Our chance**: Sky Bet's fair chance nudged half-way towards the model, but never by more than
   5 points (2–3 with little data) or a fifth of Sky Bet's own chance, so long shots can't look like big value.
4. **Verdict**: the average return per £1 at our chance: Great Value +15% or more, Good Value +5% to +15%
   ("Possible Value" when data is thin), Fair Price within ±5%, Small Cost for likely outcomes slightly short,
   otherwise Poor Price.
5. **Other markets** use the same goals model: each goals line, BTTS, first-half result (about 45% of goals come
   before half-time), half-time/full-time and correct score.
6. **Goalscorers** (anytime and first), for players in the scorer tables: goals per game, scaled to the team's
   expected goals in the match. A player's record is blended with a typical rate for his position (forward 0.35,
   midfielder 0.12, defender 0.04 goals a game) worth 10 games, so early-season bursts (a defender's 2 early
   headers) and slow starts are evened out; after 20+ games his own record counts most. The bookmaker's margin is
   estimated from the whole market. Players who haven't scored yet get the bookmaker's chance and no verdict.
   Not checked yet: corners, cards, double chance, shots on target, score-or-assist.

**How we checked it (model v3, 3 December 2026).** Replaying 251 finished games, each predicted only from games
before its kick-off, v3's goals model scored slightly better than v2's (home/draw/away log loss 1.0528 against
1.0538; over 2.5 goals 0.6889 against 0.6901), well within chance, so the weighting was kept as "no worse". Both
beat guessing (1.0986), but only modestly: with about one season saved, the model is a gentle nudge on the
bookmaker's price, which is how it's used. Re-run it on a **copy** of your database:
`python tools/backtest-model.py <copy.db>`. Whether it beats the bookmaker needs saved odds and about 100 games
(the Predictions page's report).

## Configuration

Settings live in `src/main/resources/application.yaml`; API keys only on the app's Settings page.

| Setting | What it does |
|---|---|
| `football.tournaments` | Tournaments shown and refreshed (The Odds API keys without `soccer_`) |
| `stats.leagues` | Domestic leagues that may be fetched for form and tables |
| `stats.league-scorers` | `false` saves a call per league (Key players then shows tournament goals only) |
| `goal-api.refresh-minutes` / `max-games` / `reserve-calls` | Live Stats refresh rate, games you can tick, calls kept spare |
| `goal-api.leagues` | GOAL API league id for each tournament |
| `goal-api.daily-calls` | Your GOAL API plan's calls a day (free: 1,000) |
| `odds-api.monthly-credits` / `reserve-credits` | Your Odds API plan's credits a month (free: 500), and those kept for bet windows (20) |
| `local-app.*` | Who the app is, for the template: its name, port (`server.port`), `sportsbetting.localhost`, where its data and log go, and the words of Setup and Clear Data |
| `settings.defaults.*` | Each setting's default (Reset Default Settings puts these back) |
| `store.file` | The SQLite database. Normally left blank: the location is chosen in Setup (Storage) and remembered in your user's Java preferences (the registry on Windows: `freid001\sportsbettingassistant`) |

To add a tournament (e.g. the Championship): add its key to `football.tournaments`, its code and GOAL API league
id to `Competitions.java` (and the code to `COMP_CODES` in `match-stats.js`), its display name in `football-data.js`,
and its GOAL API league id to `goal-api.leagues`.

## Local data

Everything fetched is saved so pages load without spending calls, all in **one SQLite file**: the one picked in
Setup (e.g. `Documents\Sports Betting Assistant\sports-betting-assistant.db`). Open it with IntelliJ's database tool or
[DB Browser for SQLite](https://sqlitebrowser.org) if you want to look inside.

Tables (created automatically; the app's are in `BettingSchema.java`, the settings tables are the template's):

| Table | Contents |
|---|---|
| `teams`, `competitions`, `competition_teams` | Clubs and countries with crests, which competition they're in |
| `matches` | Results and fixtures (score, half-time, stage), indexed by team and competition |
| `scorers` | Top scorers per competition, with each player's position |
| `squads` | Each team's players and positions (Refresh Matches: teams playing in the next 2 weeks, kept for a month) |
| `odds_fetches`, `odds_events`, `odds_prices`, `odds_extra_fetches` | Bookmaker odds: each refresh, its matches, every price (per bookmaker), and when each match's extra markets were fetched from each bookmaker |
| `live_games`, `live_stats`, `live_stat_rows`, `live_players` | Live Stats: ticked games, scores, stats, shooters |
| `favourites` | Your favourite teams |
| `head_to_head`, `head_to_head_matches` | Head to head for a fixture: totals and the last meetings (kept a week) |
| `refreshes` | When things were last refreshed (calls left per API: Steward's `steward_allowance`) |

Only the fields the app uses are kept, so the database is much smaller than the raw API answers, and pages
read from indexed tables instead of parsing JSON.

- **Start fresh**: stop the app and delete the file (favourites go too), then refresh odds and stats.
- **Back up or move it**: copy the file while the app is stopped. Don't run the app on a file inside a
  synced folder (e.g. Google Drive); copy a snapshot there instead.

## How the UI is built

Every page is a Thymeleaf template with plain JavaScript; there is no front-end build step. The page head, top bar,
styles, UI kit (`UI.block`, `UI.box`, `UI.toggle`...), Setup and Settings are the template's: see
[its README](https://github.com/clockworkcastle/quartermaster#how-the-ui-is-built). This app adds its pieces to them:

- **Its pages** in the top bar, and **its pieces** of the template's pages: `config/BettingUi.java` (`NavItem`s and `UiSlot`s).
- **Its additions to every page's head and top bar** (its styles, the Stake bar): `templates/betting/page.html`.
- **Its parts of Setup and Settings** (General's Stake Bar / Animations / Sounds rows, the APIs card, Setup's API
  Keys words, the Clear / Reset / Delete pop-ups' boxes): `templates/betting/settings.html`, with
  `static/js/pages/settings-page.js` (it uses the template's `window.Settings`).
- **Its own styles** (odds badges, match pages): `static/css/app.css`, on top of the template's.

Wording conventions:
- Keep labels short and consistent.
- Capitalise button labels ("Clear Data").
- Pop-ups repeat the page's block, without its title.
- Cost lines read with the number first ("12 credits per refresh", "(max)" rather than "up to").

## Project layout

```
src/main/java/io/github/freid001/sportsbettingassistant/   (laid out by role)
  SportsBettingAssistantApplication.java   starts the app (LocalApp.run: the template's)
  config/       application.yaml's settings as records, its two API keys (BettingApis: GOAL required, The Odds API optional), its pieces of the
                template's pages (BettingUi)
  controller/   the pages and /api endpoints (Football, match stats, Live, Odds, Favourites, Predictions, Settings)
  service/      the work: Refresh Matches, Live Stats, Refresh Odds, live odds at each bet window, settings
  repository/   all the SQL: one repository per area (games, players, stats, favourites, live, media, odds,
                predictions), and BettingSchema (databases from before Flyway)
  model/        football reference data (Competitions, TeamNames); our own data model grows here
  vendor/       the outside APIs: goalapi/ (GOAL API client and its answers), theoddsapi/, bbc/
src/main/resources/
  application.yaml
  db/migration/ the tables (Flyway: V1__tables.sql, then V2__..., never editing one that has run)
  templates/betting/   the pages (football, football-match, bets, horse-racing) and its pieces of the template's
  static/js/    shared/ (helpers, value check, favourites, guide), pages/ (each page's script), match/ (the match
                page's cards), live/ (Live Stats, commentary, in-play, goal alerts)
                (pages are built from the template's kit: UI, Cards and Footers, and its notify / progress pop-ups)
src/test/java/  JUnit tests (support/FakeServer.java stands in for the APIs)
docs/           decisions.md (why it's like this), openapi.yaml (the app's API, kept current by OpenApiFileTest)
src/test/js/    Node tests (on the template's loader and small fake browser)
```

Built with Spring Boot 4, SQLite, Thymeleaf, Bootstrap 5 and plain JavaScript.

## Tests

```bash
mvn test                                                           # Java tests + coverage report
node --test "src/test/js/*.test.js"                                # page scripts
node --test --experimental-test-coverage "src/test/js/*.test.js"   # page scripts with coverage
```

- Java coverage report: `target/site/jacoco/index.html` (open it after `mvn test`).
- Every API answer is `{"data": ..., "meta": ...}` (Quartermaster's format, B19): a list in `data.items`, the
  prediction log a page at a time, and odds answers saying where from, when, and the credits spent and left.
- `docs/openapi.yaml` is the app's API as built: `OpenApiFileTest` starts the app and fails if the API has changed,
  rewriting the file so the change is committed with the code (the first run after an API change fails once).
- API clients are tested against a small fake web server, so tests never call the real APIs or use credits.
- The JavaScript tests run the real page scripts in a small fake browser with Node's built-in test runner,
  so there is nothing to install. They use the template's test loader and load its kit (app.js, ui.js, cards.js) from
  the template's folder beside this one (`../java-local-app-template`), or from `TEMPLATE_DIR` if it's somewhere else.
