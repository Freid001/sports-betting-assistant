## Context

`StatsRefreshService.plan()` lists Refresh Matches' calls with its own due rules; `GoalStats` fetches with
`GoalApiClient.getJson(path, params)` and saves; `RefreshBreakdowns` and `OddsBreakdowns` turn the lists into
Steward `Calls` for the pop-ups. Steward 0.12 now has endpoints (`@StewardApi`, `@ForEach`, `@Pages`, `@SaveWith`,
`@StaleAfter`), typed actions (`StewardAction`, `publish`, `@StaleOn`) and `@Describe` with `CallNames`.

## Decisions

1. **One interface, the app's class behind it.** `GoalEndpoints` is implemented by `GoalCalls`, which calls the
   guarded `GoalApiClient` (paths and parameters in `vendor/goalapi`). `GoalStats`' `saveX` methods are split into
   fetch and save; `@SaveWith("@goalStats.saveResults(#league, #response)")` saves each answer. A failed or empty
   answer saves nothing and leaves the call due (Steward logs a fetch only after a save).
2. **Due rules map to annotations:** fixtures 6 hours (`@StaleAfter`); results, table, scorers, squads on
   `GameFinished`; teams on `NewSeason`. The scorers re-read (a table read before its update time) is a
   `StalenessPolicy` for that endpoint.
3. **`GameEnds` publishes the actions** from the saved fixtures (no calls): games kicked off ≥ 2 hours ago since its
   last check (kept in the app's settings), and games of the last 3 days still without a result, each as
   `GameFinished(league, game, [home, away])`; `NewSeason` once the season start has passed since the last check.
   Run at the start of each refresh and estimate, so what's due is current.
4. **Lists as `@ForEach`:** a `RefreshLists` bean gives my competitions, those with games in 30 days plus their
   clubs' other leagues, and teams playing in 2 weeks soonest first; `after = "fixtures"` so they're read once the
   fixtures are saved. Unticked parts aren't added to the plan.
5. **Results pages:** `@Pages(param = "page", atMost = 5, until = "@goalStats.lastResultsPage(#league, #response)")`:
   the season's last page, or saved games reached once the season is saved, as now.
6. **Words:** `@Describe` per endpoint as `RefreshPlan` words them today; `CallNames` names leagues and teams.
   Squads are grouped by team's kick-off day today: if `@Describe`'s group can't give that, task 4.0 decides between a
   small Steward addition and grouping by competition.
7. **Odds:** The Odds API's calls as endpoints in `vendor/theoddsapi` the same way (match result per competition,
   extra markets per game, bet windows), after GOAL API; their due rules come from what Refresh Odds does today.

## Risks / Trade-offs

- A different due rule would spend more calls: each part's test compares Steward's planned calls with today's
  `RefreshPlan` for the same saved data before the old code goes.
- An app that never publishes `GameFinished` would never refetch results: `GameEnds` runs before every refresh and
  estimate, and is tested.
