## ADDED Requirements

### Requirement: Our own odds model
Prices SHALL be held, saved and served as the app's own records (`Match`, `Bookmaker`, `Market`, `Price`), with our game ids, ISO-8601 UTC kick-offs and decimal odds, and The Odds API's field names SHALL appear only in `vendor/theoddsapi`.

Checked by: `VendorBoundaryTest`, the odds model tests

#### Scenario: A price from The Odds API
- **WHEN** The Odds API lists Arsenal v Spurs (`commence_time` 2026-12-06T15:00:00Z) with Sky Bet's home price 2.1
- **THEN** the app holds `Match(game 1234, Arsenal, Spurs, 2026-12-06T15:00:00Z)` with `Price(skybet, h2h, Arsenal, 2.1)`, and `/api/football/games/epl` answers those names

#### Scenario: Vendor names stay in the adapter
- **WHEN** a service reads `commence_time` from an answer
- **THEN** `VendorBoundaryTest` fails naming the file

### Requirement: Capabilities reported
`GET /api/capabilities` SHALL say which capabilities have a provider, so pages can hide what isn't available.

Checked by: the capabilities controller test

#### Scenario: Odds available
- **WHEN** The Odds API is configured as the odds provider
- **THEN** `/api/capabilities` answers `{"odds": true}`
