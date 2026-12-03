# Implementation Plan: Value Check Model v3

**Branch**: `001-value-check-model-v3` (on `bet-assistant`) | **Date**: 2026-12-03 | **Spec**: [spec.md](spec.md)

## Summary

The bookmaker's margin is removed by Shin's method in the one shared function, so every caller changes together. The
goals model takes every finished game from the last 365 days, weighted by age, so the confidence count becomes real.
A new History part of Refresh Matches reads GOAL API's results further back, through the same endpoint already used.
Per-competition views (league tables, a competition's results) stay on this season, so the older games only feed the
model and head to head.

## Technical Context

**Language/Version**: Java 25 (Spring Boot 4), plain JavaScript (browser, tested with Node 22)
**Primary Dependencies**: java-local-app-template; no new ones
**Storage**: SQLite (`games` table; no schema change. History is recorded in `refreshes`)
**Testing**: JUnit with `support/FakeServer`; `node --test` for the scripts
**Constraints**: GOAL API 1,000 calls a day, live reserve 50; no real calls in tests or while building
**Scale**: about 120 teams, about 600 games a season per league

## Constitution Check

| Principle | Check |
|---|---|
| I. Read-only | ✅ No change |
| II. Framework is the rulebook | ✅ Value threshold, avoided markets and stakes unchanged. Takes effect the next day |
| III. Honest estimates | ✅ This is the point: worked examples in the spec, tests, model version 2026-12-03, decision B12 |
| IV. Spend nothing unseen | ✅ History costs are shown in the pop-up and spent only when ticked. Reserve respected. Partial runs kept |
| V. Keys local | ✅ No change |
| VI. Our model, vendors as adapters | ✅ History goes through the existing GOAL API client and `matchesJson`. No vendor shapes leak |
| VII. Spec, test, code | ✅ Tests first (tasks.md) |

No violations, so no Complexity Tracking needed.

## Design

### 1. Shin's method (US2) · `static/js/shared/football-data.js`

`fairChances(prices)` keeps its signature and return value (`{chances, margin}`), so all five callers change with
it: `value-check.js` `assess()` (Match Result, BTTS, goals lines, first half, HT/FT, correct score),
`match-bets.js` (markets without a check, and the margin note), `match-prediction.js` (prediction log),
`football-page.js` (list chances).

```
π = 1/odds, Π = Σπ
if Π ≤ 1: return π/Π (no margin)
bisect z in [0, 0.5): p(z)ᵢ = (√(z² + 4(1−z)πᵢ²/Π) − z) / (2(1−z));  Σp falls as z rises; stop when |Σp − 1| < 1e-12
```

Player markets keep their own margin estimate (`assessMarkets`, the anytime-scorer scale) and are unchanged.

### 2. Weighted games and real confidence (US1, US3) · `match/match-stats.js`, `shared/value-check.js`

- `match-stats.js` has the same "which games feed the model" logic twice (the match page's draw, and
  `loadViews` for the Bets page). Fold both into one `modelViews(homeAll, awayAll, kickoff)`:
  - keep games kicked off in the 365 days before the match;
  - each view gets `w = exp(−0.0065 × days before kick-off)`;
  - venue games if both sides have 5+, else any venue with `anyVenue = true` (×1.15, as now);
  - the Goals profile and its note keep using the last 10, unweighted (FR-007).
- `value-check.js` `model()`: `mean(views, f)` becomes a weighted mean (Σwf / Σw). With no `w`, weight 1, so older
  callers and tests behave as before.
- Confidence keeps `Math.min(home.length, away.length)` against the same levels. It's fixed because the lists now hold
  every game in the year, not 10.
- `MODEL_VERSION = '2026-12-03'`.

### 3. A team's games from the database · `repository/FootballRepository.java`

- `teamResults(teamId)`: finished games in the last 400 days, newest first, up to 120 (was the last 30).
- `standingsJson` (worked out from results) and a competition's FINISHED list: **this season only**
  (`kickoff_at >= GoalStats.seasonStart(today)`), so last season's games never enter this season's table.

### 4. History (US4) · `vendor/goalapi/GoalStats.java`, `service/StatsRefreshService.java`, controller, `pages/football-page.js`

- `GoalStats.saveHistory(code)`: pages `/leagues/{id}/results` (100 a page, newest first) from offset 0, keeping
  every finished game kicked off on or after **last season's start** (1 July, a year before this season's). It stops at
  the first older game or the last page, up to `HISTORY_PAGES = 15`. It saves through `matchesJson` and `saveMatches`
  (adding, never deleting), and marks `history/<code>/<last season start>` only when it reached an older game or the
  last page. It returns the calls made.
- Cost estimate (no calls): per league, `ceil(games expected ÷ 100)`, from the saved count of this season's games plus
  a season's typical total (`Competitions.SEASON_GAMES`: PL 380, EL1 552, CL 189...; 400 if unknown). A league
  already marked costs 0.
- `StatsRefreshService.Parts` gets `history` (off by default). `run()` fetches history for my competitions and the
  leagues their clubs play in, after the normal parts, while `calls left − reserve` covers the next league's estimate.
  Otherwise it stops with a clear step message.
- `estimate()` adds `historyCalls` and `historyLeagues` (each `{code, calls, done}`).
- `POST /api/football/stats/refresh` takes `history=true`. The Refresh Matches pop-up gets a **History** tick tile with
  "about N calls" and per-league notes, greyed out when there aren't enough calls, matching the existing tiles.

### 5. Docs

- Fold v3 into `specs/value-check.md` (as built), and add `specs/stats.md` ST-13–15.
- Decision **B12**: model v3, Shin and weighting, with the backtest result.
- README: "How the value check works", Data sources (the History cost) and the History tile.

## Testing approach

- **Scripts:** `value-check.test.js` (Shin's numbers from the spec, the weighted mean, confidence from 14 or 25
  games, version), and a test for the views (365-day cut-off, weights, the venue rule, the profile staying on 10).
  `football-page.test.js` (the History tile, its cost, greyed out when short).
- **Java:** `GoalStatsTest` (history pages to last season's start, stops at an older game, marks complete only then,
  keeps a partial run unmarked), `FootballRepositoryTest` (the table ignores last season; a team's results go back a
  year), `StatsRefreshServiceTest` (estimate, reserve, History off by default).
- **Backtest (SC-002, SC-003):** a read-only copy of the database, replaying each finished game from earlier games
  only, v2 against v3. Results go into the spec.

## Risks

- **How far back GOAL API's results go** isn't known until the first real run. The page cap (15) bounds the cost, and
  the first run's log says what it reached.
- **Weighting with very little data** (early season, no history) behaves like v2, so nothing is worse than now.
- **Bets page performance:** up to 120 games per team instead of 30. That's small: one SQL query per team, as now.
