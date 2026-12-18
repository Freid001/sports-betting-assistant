# API Calls: What the App Spends, and Why

The app uses two paid-for allowances: **GOAL API** (1,000 calls a day) and **The Odds API** (500 credits a month). This
page lists every call the app makes, what it costs, when it happens, and how the app keeps count. The app counts with
[Steward](https://github.com/clockworkcastle/steward), which comes with Quartermaster.

Reading anything that's saved (pages, match pages, the live page between refreshes) costs nothing. Only the actions
below spend calls.

## Every call

| What | API | Costs | When | Priority |
|---|---|---|---|---|
| **Refresh Matches**: teams, fixtures, results | GOAL | about 6 calls per competition with fixtures, about 3 per domestic league its clubs play in | when you press it | normal |
| **Refresh Matches**: squads | GOAL | 1 call per squad (teams playing within 2 weeks; a squad is kept for a month) | when you press it | normal |
| **Refresh Matches**: History (ticked) | GOAL | up to 15 calls a league, **once**: a league already saved costs 0 | when you press it with History ticked | optional |
| Head to head | GOAL | 1 call, the first time a match page is opened, then again once it's a week old | opening a match page | normal |
| **Refresh Odds**: match result | Odds | about 2 credits per competition with fixtures | when you press it | normal |
| **Refresh Odds**: extra markets (ticked) | Odds | up to 1 credit per ticked market per match | when you press it | normal |
| **Live refresh** of followed games | GOAL | each refresh: 1 call per competition (scores) + per followed game 1 (stats) + 1 (commentary, if Live Commentary is on); + 1 per goal, card or sub | every Data Refresh (Settings: 1, 2, 5 or 10 minutes) while a followed game is on | normal |
| **Bet-window odds** of a followed game | Odds | 1 credit per market ticked for the window (finding a game Refresh Odds hasn't saved: free) | at each Bet Window (Settings: 30', HT, 60', 80'); no Refresh Odds needed first | **essential** |
| Post-match stats (the FT button) | GOAL | 1–5 calls, as ticked in its pop-up | when you press it | normal |
| Line-ups of a followed game | GOAL | 1 call, once | at its first refresh in play (kick-off, or at once when ▶ is pressed during the game); never again once saved | normal |
| The Odds API's credits left | Odds | free (its sports list) | when the app starts, and Settings' usage box | normal |

Only the **live refresh** and **bet-window odds** happen on their own, and only for games you follow. Everything else
happens when you press a button, and its pop-up shows the cost first.

## How often each thing needs fetching

| Data | Changes | Fetched |
|---|---|---|
| Past seasons (History) | never | once per league |
| Squads | a few times a season | kept a month, then again on Refresh Matches |
| Teams, fixtures | weekly | Refresh Matches |
| Results, tables | after each match | Refresh Matches, or live while followed |
| Odds | constantly | Refresh Odds; bet windows while followed |
| Live stats, commentary | every minute of a game | each Data Refresh while followed |

There's no schedule yet. Every refresh except the live one is a button. "Automatic refresh with a budget" is planned
as its own change.

## How the app keeps count

**Steward counts every call.** Each client has a guard: before a call is sent, Steward checks the allowance can take
it, and after the answer it reads the API's own numbers (GOAL API's `X-RateLimit-*` headers, The Odds API's
`x-requests-remaining`, `x-requests-used` and `x-requests-last`). **The API's count always wins** over the app's. A
call Steward refuses is never sent. Out of credits, The Odds API's own "0 left" stops every odds call; a refused call
without credit numbers (a bad key) blocks nothing.

**Spare calls and priorities.** Some of each allowance is kept for the work that matters most:

| Priority | May spend | Used by |
|---|---|---|
| essential | everything left | bet-window odds |
| normal | all but the spare: 50 GOAL API calls (`goal-api.reserve-calls`), 20 Odds API credits | almost everything |
| optional | only above 20% of the allowance | History |

So a History backfill can't use the calls a live game needs, and testing markets can't use the credits a bet window
needs.

## What "learning" means

Steward also **learns what a live refresh really costs**. A live refresh varies: goals, cards and subs each cost a
call, and you can't know them in advance. So:

1. Each live refresh is recorded with the calls it really made, filed under its settings, for example
   "every 5 min, commentary, 1 game".
2. Until there are 3 such records, a refresh is reckoned at **3 calls a game** with Live Commentary on, **2** without.
3. From the 3rd record on, it's the **average of the last 10**.
4. A whole match is that times the refreshes in 2 hours (24 at every 5 minutes). "About 72 calls" is 3 × 24.

**It's an estimate, never a promise.** A match with lots of goals, cards and subs costs more than its average, a
quiet one less. The calls *left* are exact (the API's own count); what a match *will* cost is not. That's why it's
always worded "about" or "~", and why the spare calls exist.

That figure is used in three places:
- Following a game checks a whole match fits today first. If not, it says "A full match needs about 72 GOAL API calls,
  40 left today" and follows nothing.
- The ▶ button's tooltip: "A full match: about 72 GOAL API calls · 11 more today".
- Settings' GOAL API box: "3 calls per data refresh (72 per match)" (click it for the calls one refresh makes) and "11 more matches today" (Steward's usage
  level for a match: how many more fit in what's left now, and how many a day covers).

**Learning only changes these estimates.** It never changes a setting, a limit, the spare calls or how often anything
refreshes. Changing a setting (for example Data Refresh from 5 to 2 minutes) starts a new set of records, because the
cost depends on it.

Refresh Matches and Refresh Odds aren't learnt: their cost is exact. The app counts what only it knows (competitions
due, squads due, ticked markets, ticked feeds) and **Steward prices it**: every number you see is Steward's.

## Where each number comes from

| You see | From |
|---|---|
| A pop-up's usage box, its cost and its choices (All, What Fits, Important Only, Not Now) | Steward's offer for that work (`/api/allowances/…/estimate`), drawn by the template's `UI.offer` |
| Refresh Matches' four boxes, Refresh Odds' two | Steward's line for each part, number first ("75 calls (max)") |
| What Fits in Refresh Matches | Steward: the parts in order, the squads cut down to what fits, soonest games first |
| Show API Costs badges | Steward's line for that button's work (the template's cost badges) |
| Settings › APIs' rows | the same Steward lines, but each refresh priced from fresh (as if nothing were saved: what it costs, not what's due now); a followed match is Steward's learnt cost |
| ▶ follow's "about 72 calls · 11 more today", and its refusal | Steward's likely cost of a refresh (learnt) × the refreshes in a match, against what Steward says is left |
| Clicking a cost in Settings' usage boxes | Steward's calls lists: Refresh Matches' of `GoalEndpoints` (`RefreshBreakdowns`) and The Odds API's of `OddsEndpoints` (`OddsPlan`: a call per competition for the match result, a call per favourite's match for the extra markets, one for a bet window), with the action's priority, What Fits' order and why a call isn't due |
| Usage bars (used, left, reset) and the warnings under them | Steward's allowance (`/api/allowances`), drawn by the template's usage box: its count, corrected by the APIs' own headers, and its warnings ("runs out around …", "ran out on 4 of the last 7 days …") |
| The Low / Medium / High badge | Steward's usage level for a followed match (`/api/allowances/{resource}/level`), against the app's bands: 60 and 25 a month (odds), 10 and 5 a day (stats) |

The app's work is declared to Steward as action classes (`model/actions/`): teams, fixtures, results, squads (as many
as fit), history (optional), post-match, highlights, live-refresh (2 calls a game, 3 with commentary), odds,
extra-markets (as many as fit), bet-window (essential), live-odds-test; and two that cost nothing, game-finished and
new-season. Squads are fetched again only once the team has played since its squad was saved. The calls themselves are
`GoalEndpoints` and `OddsEndpoints`: `@Cost(1)` on each interface, rules that name classes (`@ForEach(RefreshLists.Mine.class)`),
never code written as text (`StewardRulesTest`).

Every GOAL API call outside a live game is a `GoalEndpoints` method, so Steward decides when each is due and logs it:
History (`history(league, page)`, due again each new season), head to head (`headToHead(game)`, a week), line-ups and
highlights (`lineups(fixture)`, `highlights(fixture)`: due until something is found, then never again). Live refreshes
stay the app's own calls.

## What's configured where

| What | Where | Default |
|---|---|---|
| GOAL API calls kept spare | `goal-api.reserve-calls` in `application.yaml` | 50 |
| Odds API credits kept for bet windows | `OddsApiAllowance` (code) | 20 |
| Optional work's floor | each allowance (code) | 20% |
| Allowance sizes | each allowance (code): 1,000 a day, 500 a month | the free plans |
| How often followed games refresh | Settings › APIs › Live Data › Data Refresh | 2 minutes |
| Live commentary on or off | Settings › Live Commentary | on |
| Which bet windows fetch odds | Settings › Bet Windows | HT, 60', 80' |
| Games you can follow at once | `goal-api.max-games` | 20 |
| Badges showing each button's cost | Settings › General › Show API Costs | off |

## Seeing it

- **Settings › APIs**: each API's usage bar (used, left, when it resets), what each thing costs at your settings, how
  many more matches fit, and anything Steward has noticed (for example an API that stopped sending its usage headers).
- **Show API Costs**: a small badge on each button that spends calls ("1 call", "~72 calls").
- **`GET /api/allowances`**: each allowance now (limit, spent, left, spare, reset, warnings). No calls.
- **`GET /api/football/live`**: the live state, with `matchCost` (`each`, `left`, `more`). No calls.

Refresh Odds is decided on the server (`OddsPlan`, `POST /api/football/refresh-odds`): the match result for each
competition with games, then the ticked extra markets the bookmaker offers for each favourite team's match, soonest
first. The page sends only the choice picked in its pop-up (`matchResult`, What Fits' `upTo`), so Settings' rows, the
pop-up's price and what's fetched are one list.

Every cost the Settings page shows is Steward's (settings-costs-from-steward): the Odds API rows are the totals of its
calls lists (`/api/allowances/actions/{odds,extra-markets,bet-window}/calls`), and each note next to a toggle is its price
of that action (`/api/allowances/actions/{action}/price`: `extra-markets?markets=btts` "1 credit", `live-refresh?commentary=true`
"3 calls"). The page holds no prices.

