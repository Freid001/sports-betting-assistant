## Why

The app works out by hand what Steward now does: which GOAL API calls are due and why (`RefreshPlan`, the due checks
in `StatsRefreshService`, `RefreshBreakdowns`, `OddsBreakdowns`). With Steward's endpoints and typed actions (0.12),
the app only describes its APIs and says when games finish; Steward plans, counts, explains and fetches.

## What Changes

- **GOAL API as Steward endpoints:** `vendor/goalapi/GoalEndpoints` (`@StewardApi("goal-api")`), one method per call
  (teams, fixtures, results by page, table, scorers, squad), implemented over the guarded client; each saves through
  `GoalStats` (`@SaveWith`). GOAL API's paths stay in `vendor/goalapi`.
- **When it's due, declared:** fixtures `@StaleAfter("6h")`; results, table, scorers and squads
  `@StaleOn(GameFinished.class)`; teams `@StaleOn(NewSeason.class)`.
- **The app's two actions:** `record GameFinished(String league, long game, List<Long> team)` and `record NewSeason()`,
  published by `GameEnds` at the start of a refresh: each game that kicked off 2 hours or more ago since the last
  check, each game of the last 3 days still without a result, and a new season once 1 July has passed.
- **Refresh Matches from Steward's plan:** the ticked parts' endpoint calls, `@ForEach` over the app's lists (my
  competitions, those with games in 30 days and their clubs' other leagues, teams playing in 2 weeks, soonest first),
  after fixtures; What Fits cuts squads as now.
- **The pop-ups read as now:** `@Describe` on each endpoint and a `CallNames` bean (league codes and team ids to names).
- **Removed:** `RefreshPlan`, `RefreshBreakdowns`, `OddsBreakdowns`, the due checks (`teamsDue`, `fixturesDue`,
  `resultsDue`, `squadsDue`), the Calls lists in `BettingActions` that endpoints replace.
- **Kept:** the two allowances and keys, History (an action of its own, optional), live (its own actions), the pages,
  the model, the value check. `OddsCredits` is already gone.

## Capabilities

### Modified Capabilities
- `stats`: refreshes follow Steward's plan; a game's end makes its data due.
- `odds`: credits left from Steward's balance (odds calls stay as they are: decision B28).

## Out of Scope

- Changing what the pages show, the value rule, or the cost limits.
- Any real API call while building: tests use `support/FakeServer`.
- The BBC scraper (not an allowance) and live refreshes (already Steward actions).
- The Odds API's calls as endpoints: no due logic to hand over (B28); in the ideas backlog.

## Impact

Needs Steward with typed actions (0.12). No new tables: Steward's fetch log takes over the app's `refreshed_at`
markers for these calls (kept for History). Saved data stays.
