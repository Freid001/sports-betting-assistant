# Proposal: Actions As Classes, Typed Endpoint Rules

## Why

The app declares Steward work three ways: 12 `Action.of(...)` constants (`BettingActions`, registered one by one in
`BettingActionBeans`), 2 action classes (`GameFinished`, `NewSeason`) and the endpoint interfaces. The endpoints hold
code as text (`@SaveWith("@goalStats.saveFixtures(#league, #response)")`, `@ForEach(values = "@refreshLists...")`,
`@Cost("#markets.split(',').length")`), which the compiler doesn't check. `GoalEndpoints` shows no cost at all. Steward's
change `typed-endpoint-rules` makes classes and typed rules possible; this moves the app onto them.

## What Changes

- **Every action is a class** in `model/actions/`: `Teams`, `Fixtures`, `Results`, `Squads`, `History`, `PostMatch`,
  `Highlights`, `LiveRefresh`, `Odds`, `ExtraMarkets`, `BetWindow`, `LiveOddsTest`, beside `GameFinished` and
  `NewSeason`. Each carries its API, cost, priority and "up to" as annotations; `LiveRefresh` works its cost out in
  `cost()` (2 calls a game, 3 with commentary). `BettingActions` and `BettingActionBeans` go.
- **`GoalEndpoints`:** `@Cost(1)` on the interface; `@ForEach(Competitions.class)`, `@ForEach(ResultsLeagues.class)`,
  `@ForEach(ScorersLeagues.class)`, `@ForEach(TeamsPlayingSoon.class)` (small beans replacing `RefreshLists`' methods);
  results' last page from a class. No `@SaveWith`: `GoalCalls` saves with `Endpoints.save(...)`.
- **`OddsEndpoints`:** `@Cost(1)` with `@CostEach` on `markets`; the free calls `@Cost(0)`.
- **Nothing the person sees changes:** the same names, costs, pop-ups, calls lists and `/api/allowances/...` answers
  (action names stay "teams", "squads", "post-match"…; pages keep asking with `units`).

## Capabilities

### Modified Capabilities
- `code-health`: a check that the app's Steward rules hold no code as text and that every action is a class.

## Impact

`config/` (`BettingActions`, `BettingActionBeans` removed; `RefreshBreakdowns`), `model/actions/`, `service/`
(`RefreshLists` slimmed, `StatsRefreshService`, `LiveRefresher`, `SettingsService`), `vendor/goalapi/`
(`GoalEndpoints`, `GoalCalls`, `GoalStats`), `vendor/theoddsapi/` (`OddsEndpoints`, `OddsCalls`), their tests, the
README's Steward section and `docs/decisions.md`. Needs Steward's `typed-endpoint-rules`.

**Out of scope:** merging the Refresh Matches parts into the endpoints themselves, deleting `FetchLogCarryOver`,
automatic fetching, Spring HTTP interfaces for the clients.
