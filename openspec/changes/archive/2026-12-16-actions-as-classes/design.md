# Design

## Context

Actions are named by the pages (`/api/allowances/actions/squads/confirmation?units=40`) and by `Calls` beans in
`RefreshBreakdowns`/`OddsBreakdowns`. `StatsRefreshService` runs `action.times(units)`; `LiveRefresher` runs
`liveRefresh(commentaryOn)` with settings. `GoalEndpoints` saves through `GoalStats` via `@SaveWith`, and `RefreshLists`
supplies the `@ForEach` values.

## Goals / Non-Goals

**Goals:** one way to declare an action; no code in annotation strings; the GOAL API's cost visible; no visible change.

**Non-Goals:** fewer Refresh Matches parts; changing any cost or wording.

## Decisions

- **Names.** A class's name is its kebab case, so `PostMatch` is "post-match" and `Odds` "odds"; the four with spaces
  today become "extra-markets", "live-refresh", "bet-window", "live-odds-test". The pages follow. Their learnt costs
  aren't copied over (that would mean the app writing into Steward's own tables): only live refresh's is learnt, and
  it re-learns within a few refreshes.
- **Units kept.** Counted actions (`Squads`, `Results`, `ExtraMarkets`...) have no fields; the app runs and confirms
  them `units` times, as now, so the pages don't change.
- **Values classes** are small records inside `RefreshLists` (`Mine`, `ResultsLeagues`, `ScorersLeagues`,
  `TeamsPlayingSoon`), each asking it for one list; the results' last page is `GoalStats.ResultsDone`.
- **Saving in `GoalCalls`:** each method fetches, then `Endpoints.save(() -> stats.saveX(..., body))`, then returns the
  body: the fetch-log row and the save stay one transaction (Steward's guarantee), and a failed or empty answer still
  can't wipe saved data (`GoalStats`' existing checks).
- **The check:** `StewardRulesTest` reads `vendor/` and `model/actions/` and fails on `"@` or `#` inside a Steward
  annotation, and on `Action.of(` anywhere in `src/main`.

## Risks / Trade-offs

- Renaming four actions loses live refresh's learnt cost: it falls back to the declared 2 or 3 until relearnt.
- About a dozen small classes appear; `BettingActions` (80 lines) and `BettingActionBeans` go.
