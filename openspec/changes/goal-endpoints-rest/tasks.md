## 1. Endpoints

- [ ] 1.1 `GoalEndpoints.history(league, page)` with `@Pages(until = HistoryDone)`, its `StalenessPolicy` rule and saver; `GoalCalls` implements it
- [ ] 1.2 `GoalEndpoints.headToHead(home, away)` `@StaleAfter("7d")` with saver; `HeadToHead` action
- [ ] 1.3 `GoalEndpoints.lineups(fixture)` and `highlights(fixture)`, saved only when found, then `@StaleAfter("forever")`
- [ ] 1.4 Carry-over of old History marks and head-to-head saves into Steward's fetch log at start-up

## 2. Callers

- [ ] 2.1 `GoalStats` history and head to head read through the endpoints; `FootballStatsController` drops its week check
- [ ] 2.2 `GoalMedia` line-ups and highlights read through the endpoints
- [ ] 2.3 History's Refresh Matches part priced from Steward's calls list (`RefreshBreakdowns`, `StatsRefreshService`)

## 3. Checks

- [ ] 3.1 `GoalEndpointsRestTest`: each endpoint due / not due as the specs say (FakeServer, no real calls)
- [ ] 3.2 Existing tests green with the same numbers; JS tests green
- [ ] 3.3 Docs: `api-calls.md`, README if what the user sees changed (it shouldn't), decision B35
