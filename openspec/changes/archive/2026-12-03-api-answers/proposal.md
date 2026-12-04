## Why

Quartermaster 0.3.0 gives every API answer one top level (`{"data": ..., "meta": ...}`, Problem Details for errors,
camelCase; its change `api-answers`, decision D21). This app has to move onto it: 26 endpoints answer JSON built by
hand (`ResponseEntity<String>`), 3 answer Maps, and three names are still snake_case (`game_id`, `home_team_id`,
`away_team_id`). 21 of the 26 are stats (FootballStatsController, 7) and Live Stats (LiveStatsController, 14), whose
JSON is still in vendor shapes, so making them records is the same work as our own stats and live models (B9).

## What Changes

In three parts, each one green and committed on its own:

1. **The quick ones:** odds, football, settings, predictions and the debug endpoint answer `ApiAnswer<...>`.
   `meta` carries `asOf` (when the odds were fetched), `source` ("The Odds API"), `usage` (credits spent and left, on
   refreshes) and `warnings` (e.g. extra markets "Stopped: no credits left"). The prediction log pages
   (`?pageIndex=&itemsPerPage=`). `game_id`, `home_team_id`, `away_team_id` become `gameId`, `homeTeamId`, `awayTeamId`.
2. **Stats** (`own-data-model-stats`, folded in here): our own records for matches, tables, scorers, squads and
   head to head, filled by GOAL API's adapter; FootballRepository stores and serves them; FootballStatsController's 8
   endpoints answer them.
3. **Live Stats:** our own records for a live game, its stats, events and commentary; LiveStatsController's 14
   endpoints answer them.

Throughout: the page scripts read our names (the kit already unwraps `data`), `VendorBoundaryTest` grows to GOAL
API's names, `Json` is gone from the app (Spring's Jackson instead), and `docs/openapi.yaml` (kept by
`OpenApiFileTest`) shows every change.

Out of scope: API versioning; a second stats or odds vendor; new features.

## Capabilities

- **odds**, **predictions**, **stats**, **live**, **football-page**, **match-page**: modified: answers in the top-level
  format and our names (behaviour unchanged).
- **code-health**: modified: no hand-built answers, VendorBoundaryTest covers GOAL API.

## Impact

Every controller, the stats and live services and repositories, `vendor/goalapi`, most page scripts' field names,
their tests, `docs/openapi.yaml`, README. Needs Quartermaster 0.3.0. Big: part 1 is one run; parts 2 and 3 a few each.
