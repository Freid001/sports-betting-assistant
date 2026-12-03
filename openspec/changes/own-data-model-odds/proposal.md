## Why

The app's pages, services and tables use the vendors' own shapes. The Football page and the odds tables are in The
Odds API's shape, and stats are in football-data.org's shapes, which GoalStats builds. Changing or mixing vendors would
touch everything. Decision B9 (and the template's D14) agreed the fix: our own records, with each vendor as an adapter.
This change does Odds first, the smallest model with the cleanest boundary, to prove the pattern.

## What Changes

- Our odds records in `model/odds/`: `Match` (our game id, teams, kick-off in ISO-8601 UTC), `Bookmaker`, `Market`,
  `Price` (decimal odds), and `OddsSnapshot` (a bookmaker's markets for a match at a time or point).
- A capability port, `OddsProvider` (match result, extra markets, live markets, quota), and The Odds API's adapter
  `vendor/theoddsapi/TheOddsApiOdds` as the only place its field names appear.
- `OddsCacheService` and `OddsRepository` work in our records. `/api/football/games/{sport}` answers our records,
  documented in Swagger, and the page scripts read our names.
- `GET /api/capabilities` reports which capabilities have a provider (today: odds, yes).
- In the template (its own change): picking a provider per capability in config, HTTP interface clients with key,
  tracing and usage tracking, and one vendor-error mapping.

Out of scope: Stats and Live (their own changes, in that order), a second odds vendor, and fallbacks.

## Capabilities

- **odds**: modified: prices are our records, and The Odds API is an adapter.
- **football-page**, **match-page**: the scripts read our names (behaviour unchanged).

## Impact

`vendor/theoddsapi`, `service/OddsCacheService`, `repository/OddsRepository`, the odds controllers, `model/odds`, and the
football page and match page scripts that read prices. The odds tables keep their columns where possible, and a Flyway
`V2__` file handles any that move.
