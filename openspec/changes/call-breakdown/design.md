# Design

## Context

`StatsRefreshService` (487 lines) has two copies of the same reasoning: `estimate()` counts calls, `run()` makes them.
They already disagree slightly (the top-scorer re-read is run but not counted). A breakdown would be a third copy.
The Settings rows are drawn by the template's usage box (`Footers.usage`), whose cost rows are plain text.

## Goals / Non-Goals

**Goals:** one list of planned calls that the estimate counts, the breakdown shows and the run executes; a click-to-see
pop-up in Settings; no API calls and no new table.

**Non-Goals:** a log of past calls; Odds API breakdowns; changes to Steward.

## Decisions

- **`service/RefreshPlan`** builds `List<PlannedCall>` from saved data: `PlannedCall(part, kind, competition, teamId,
  label, why, due, pages)`. `kind` (TEAMS, FIXTURES, RESULTS, TABLE, SCORERS, SQUAD) says which `GoalStats` method runs
  it. It has `plan(Parts, boolean fresh)`: `fresh` lists every call as if nothing were saved and marks each one's `due`
  from the real state, so one list serves both Settings (all) and the pop-up (due only).
  - `estimate()` = sums of the due calls by part (pages for results); `freshParts` = sums of all of them.
  - `run()` walks the due calls in order and dispatches on `kind`. History stays as it is (own tick, own stop rule).
  - Alternative: compute the breakdown separately next to `estimate()`. Rejected: a third copy that drifts.
- **Steward around each part:** `run()` wraps each part's due calls in `steward.run(BettingActions.<PART>, units,
  null, …)` (units = the plan's count for that part), so Steward records what it really spent and its declared-vs-learnt
  check warns after 3 runs (shown under the GOAL API bar via `/api/allowances`' warnings). Squads, ranged, stop where
  the allowance can't take the next one, as now. Inside, each call runs at its part's priority via `Steward.at`. Without
  a Steward bean (some tests) the calls run as now.
- **Priority and order:** priority is the part's `BettingActions` action's `priority()` (Steward `Action` record).
  What Fits' place numbers the due calls in plan order (teams, fixtures, results, squads; squads soonest first), which
  is the order Steward's `whatFits` takes and `squadsToFetch` cuts.
- **Wording** lives in `RefreshPlan` in plain words: "Premier League · results, up to 5 pages", "Oxford United ·
  squad", with `why` per kind ("teams and their GOAL API ids", "kick-off times for the next 30 days", "form and goals
  for the model", "league positions", "top scorers' goals", "players and their season stats for the match page").
  No endpoint paths: those stay in `vendor/goalapi/`.
- **Endpoint:** `GET /api/football/stats/breakdown?part=` on `FootballStatsController` → `ApiAnswer<CallBreakdown>`
  (`model/CallBreakdown(part, priority, List<Call>)`, `Call(label, why, competition, due, order, calls)`), records with
  `@Schema`; an unknown part is a 400.
- **Template:** `Footers.usage` cost rows accept a third element `onClick` (`[text, bold, onClick]`); when set, the text
  is a kit link (`UI.link`). Generic, small; the template's usage-box spec line and test change in its own commit
  (a small fix there, D20: nothing app-specific).
- **Pop-up:** `static/js/pages/call-breakdown.js` (new, keeps `settings-page.js` under 600): `UI.modal` titled
  "<Part> Refresh", a priority badge, then `UI.rows` per competition (squads: one row per team with its kick-off),
  each "1. Premier League · results, up to 5 pages — due now".

## Risks / Trade-offs

- **Refactoring `run()`** risks changing what a refresh fetches. Mitigation: the existing `StatsRefreshServiceTest`
  cases (counted fake-server calls) must pass unchanged, plus the new "estimate matches the list" test.
- **Results pages** are only "up to" before a season's first download; the breakdown says "up to 5 pages" then, as the
  badge says "(max)".
- The top-scorer re-read becomes counted, so the results row can read 1 more than today: correct, but visible.
