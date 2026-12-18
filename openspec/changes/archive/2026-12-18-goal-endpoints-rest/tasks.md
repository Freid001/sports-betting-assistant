## 1. Endpoints

- [x] 1.1 `GoalEndpoints.history(league, page)` with `@Pages(until = HistoryDone, expect = HistoryPages)`, `@StaleOn(NewSeason)`, `@Priority(OPTIONAL)` (as the `History` action was); `GoalCalls` implements it and saves each page
- [x] 1.2 `GoalEndpoints.headToHead(game)` `@StaleAfter("7d")` with `GoalSavers.HeadToHead` (the path comes from the saved fixture, so it takes the game, not the two teams)
- [x] 1.3 `GoalEndpoints.lineups(fixture)` and `highlights(fixture)`, `@StaleAfter("forever")` with savers that say "not saved" until something is found
- [x] 1.4 Carry-over into Steward's fetch log: History marks when History's cost is first worked out, a saved head to head the first time a match page asks for it (`endpoints.fetched` writes only when nothing is logged)

## 2. Callers

- [x] 2.1 History and head to head go through the endpoints; `FootballStatsController` drops its own week check
- [x] 2.2 `GoalMedia` calls Steward's wrapped `GoalEndpoints` for line-ups and highlights (saved by the savers), and its old path only when there are no endpoints
- [x] 2.3 History's Refresh Matches part priced from Steward's calls list (`RefreshBreakdowns`, `StatsRefreshService.historyCalls`); the run still goes league by league so it can stop safely

## 3. Checks

- [x] 3.1 `GoalEndpointsRestTest`: line-ups and highlights due until found, History due again after a new season (FakeServer, no real calls); head to head's week in `FootballStatsControllerTest` (a moving clock)
- [x] 3.2 Existing tests green with the same numbers (343 Java); JS tests green (117 + 163)
- [x] 3.3 Docs: `api-calls.md`, decision B35 (README unchanged: nothing the user sees changed)
