## Why

Refresh Matches' calls (teams, fixtures, results, tables, scorers, squads) are Steward endpoints: Steward knows which
are due, prices them from its own calls lists, saves each answer with its fetch, and pages ask it the cost. Four other
GOAL API calls still go round it, through the guarded client (counted, but nothing more): History (last season's
results), head to head, line-ups and highlights. Each keeps its own "fetched already?" rule in the app (a refresh
mark, a week's check in the controller, a saved-at time), and History's pop-up cost is worked out by the app. Moving
them makes every non-live GOAL call work the same way.

## What Changes

- **Four new `GoalEndpoints` methods**, each a Steward endpoint saved with its fetch (`@SaveWith`):
  - `history(league, page)`: last season's results, a page at a time (`@Pages`, until a game older than last season
    or the last page), due until the season's history is complete, then not again until the next season;
  - `headToHead(home, away)`: `@StaleAfter("7d")` (kept a week, as now);
  - `lineups(fixture)`: due until line-ups are announced (an answer with no players saves nothing), then never;
  - `highlights(fixture)`: due until a video is found, then never.
- **The app's own "fetched already?" rules go**: History's refresh mark, the head-to-head week check in the controller,
  the line-ups and highlights "asked" checks. Steward's fetch log says it.
- **History's pop-up cost comes from Steward's calls list** (`/api/allowances/actions/history/estimate?calls=due`),
  like the other Refresh Matches parts; the app stops counting history pages.
- **Out of the calls, unchanged:** every live call (statistics, events, cards, substitutions, commentary, the day's
  fixtures): they stay `LiveRefresh` work. The Settings key check stays a direct call.
- What the person sees doesn't change: the same costs, the same "not out yet", the same week for head to head, the same
  History rules (greyed out when it doesn't fit, a run cut short kept and run again).

## Capabilities

### New Capabilities

(none)

### Modified Capabilities

- `stats`: head to head, History and its stopping rules are Steward endpoints (due from Steward's fetch log; History
  priced from Steward's calls list).
- `match-page`: line-ups and highlights are fetched as Steward endpoints (due until found).

## Impact

- `vendor/goalapi`: `GoalEndpoints` (4 methods), `GoalCalls` (their implementations), savers and `@ForEach`/`@Pages`
  rule classes; `GoalStats` (history and head to head through the endpoints).
- `service/GoalMedia` (line-ups, highlights), `FootballStatsController` (head to head), `StatsRefreshService`
  (History part: calls list), `RefreshBreakdowns` (History's calls list).
- `model/actions`: `History`, `Lineups`, `Highlights` stay as the actions the calls list as (`.as(History.class)`).
- Tests: `GoalStatsTest`, `FootballStatsControllerTest`, `StatsRefreshServiceTest`, `LiveServiceTest`,
  `football-page.test.js`, a new `GoalEndpointsRestTest`; docs `api-calls.md`.

## Out of scope

- Live calls as endpoints, and any automation (odds at bet windows, results after full time): next.
