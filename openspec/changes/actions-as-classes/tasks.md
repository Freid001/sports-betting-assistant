# Tasks

## 1. The check
- [ ] 1.1 `StewardRulesTest` (fails today: expressions in `GoalEndpoints`/`OddsEndpoints`, `Action.of` in `BettingActions`)

## 2. Endpoints typed
- [ ] 2.1 Values beans (`Competitions`, `ResultsLeagues`, `ScorersLeagues`, `TeamsPlayingSoon`) and the results' last-page class; `RefreshLists` slimmed; tests moved
- [ ] 2.2 `GoalEndpoints`: `@Cost(1)`, `@ForEach(class)`, no `@SaveWith`; `GoalCalls` saves with `Endpoints.save`; `GoalStatsTest` and `StatsRefreshServiceTest` green
- [ ] 2.3 `OddsEndpoints`: `@Cost(1)` + `@CostEach markets`, free calls `@Cost(0)`; `OddsEndpointsTest` green

## 3. Actions as classes
- [ ] 3.1 Tests: each class's name, API, cost, priority and "up to" as `BettingActions` had them; `LiveRefresh.cost()`
- [ ] 3.2 The 12 classes in `model/actions/`; `StatsRefreshService`, `LiveRefresher`, `SettingsService`, `RefreshBreakdowns`, `OddsBreakdowns` use them; `BettingActions` and `BettingActionBeans` removed
- [ ] 3.3 The four hyphenated names: pages and JS tests follow; one-off fetch-log rename (marker `actions-renamed`) with a test

## 4. Docs
- [ ] 4.1 README (Steward section), `docs/api-calls.md`, `docs/decisions.md` (B29), `openapi.yaml`; `.\run test` green; archive
