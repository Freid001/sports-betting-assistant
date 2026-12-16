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

- **Names unchanged.** A class's name is its kebab case, so `PostMatch` is "post-match", `Odds` "odds",
  `ExtraMarkets` "extra-markets"; the two whose names have spaces today ("extra markets", "live refresh", "bet window",
  "live odds test") become hyphenated. The pages and `RefreshBreakdowns` follow; Steward's learnt costs for those four
  are carried over by `FetchLogCarryOver`'s pattern (rename in the fetch log once, marker `actions-renamed`).
- **Units kept.** Counted actions (`Squads`, `Results`, `ExtraMarkets`...) have no fields; the app runs and confirms
  them `units` times, as now, so the pages don't change.
- **Values classes** sit beside `RefreshLists` in `service/refresh/` (one small bean each); `RefreshLists` keeps only
  what several of them share.
- **Saving in `GoalCalls`:** each method fetches, then `Endpoints.save(() -> stats.saveX(..., body))`, then returns the
  body: the fetch-log row and the save stay one transaction (Steward's guarantee), and a failed or empty answer still
  can't wipe saved data (`GoalStats`' existing checks).
- **The check:** `StewardRulesTest` reads `vendor/` and `model/actions/` and fails on `"@` or `#` inside a Steward
  annotation, and on `Action.of(` anywhere in `src/main`.

## Risks / Trade-offs

- Renaming four actions loses their learnt cost unless carried over: handled by the one-off rename.
- About a dozen small classes appear; `BettingActions` (80 lines) and `BettingActionBeans` go.
