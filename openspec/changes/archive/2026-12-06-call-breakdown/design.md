# Design

## Context

`StatsRefreshService` (487 lines) has two copies of the same reasoning: `estimate()` counts calls, `run()` makes them.
They already disagree slightly (the top-scorer re-read is run but not counted). A breakdown would be a third copy.
The template's `action-breakdowns` change adds `ActionBreakdown` beans, `/api/allowances/breakdown` and `UI.breakdown`,
opened from usage-box rows that name an action.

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
- **Breakdowns:** `config/RefreshBreakdowns` declares four `ActionBreakdown` beans (teams, fixtures, results, squads),
  each `calls()` = `RefreshPlan.plan(all parts, fresh = true)` filtered to its part, mapped to `Call(label, why,
  group = competition or kick-off day, due)`. The template adds priority, numbering and the pop-up.
- **Settings:** the four rows become `[text, false, {action: 'squads'}]`; nothing else in the page.

## Risks / Trade-offs

- **Refactoring `run()`** risks changing what a refresh fetches. Mitigation: the existing `StatsRefreshServiceTest`
  cases (counted fake-server calls) must pass unchanged, plus the new "estimate matches the list" test.
- **Results pages** are only "up to" before a season's first download; the breakdown says "up to 5 pages" then, as the
  badge says "(max)".
- The top-scorer re-read becomes counted, so the results row can read 1 more than today: correct, but visible.
