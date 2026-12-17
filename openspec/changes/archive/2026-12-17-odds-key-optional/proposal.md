## Why

The app works without The Odds API: stats, predictions, live and post-match need only GOAL API. Odds, markets and
the value check are extras. Setup shouldn't demand an Odds key, and without one the odds parts should say how to
turn them on rather than fail.

## What Changes

- `OddsApiKey.required()` is false (needs the template's `optional-api-keys`), so Setup finishes with only the GOAL
  key, and Settings shows GOAL API "Required" and The Odds API "Optional".
- With no Odds key, odds behave as with Bookmaker: Off, with their own line: Refresh Odds, Test Live Odds and the
  odds tiles in Settings are off, titled "Add a key for The Odds API in Settings to get odds"; the value check and
  odds columns show nothing; no Odds API call is tried; saved odds are kept.
- The Odds API usage box says "No key saved: odds are off." instead of a bar.

## Out of scope

- Making GOAL API optional.
