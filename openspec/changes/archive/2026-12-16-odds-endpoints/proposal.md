## Why

Refresh Matches is on Steward's endpoints (B28); The Odds API isn't. Its calls go straight through the client, its
Settings pop-ups are hand-built lists (`OddsBreakdowns`), and its costs are worked out in the app. For one way of doing
things, Steward should know each odds call too: what it costs, how it reads, and which ones a refresh would make.

## What Changes

- **The Odds API as Steward endpoints:** `vendor/theoddsapi/OddsEndpoints` (`@StewardApi("odds-api")`), made by
  `OddsCalls` over the guarded client: sports (free), events (free), match odds per competition, a game's odds, a
  game's markets. `TheOddsApiOdds` (the `OddsProvider` adapter) calls them instead of the client, so the services and
  our odds model don't change.
- **Costs declared:** `@Cost` from the markets asked for (1 credit per market per region), learnt from the credit
  headers as now; free calls `@Cost("0")`.
- **Never "saved recently":** prices are fetched fresh every time, so no `@StaleAfter`; Steward still checks, counts and
  plans each call.
- **Stable call keys:** match odds take the number of days ahead, not exact times, so Steward's fetch log keeps one row
  per competition and settings, not one per refresh.
- **The Settings odds rows stay the app's own preview** (`OddsBreakdowns`): the page chooses what Refresh Odds and
  Refresh Markets fetch when pressed, so a Steward calls list would only be a second copy of that choice.

## Capabilities

### Modified Capabilities
- `odds`: odds calls are Steward endpoints.

## Out of Scope

- Changing what's fetched, when, or what it costs; the value rule.
- Any real API call while building: tests use `support/FakeServer`.
- Live refreshes, Post-Match and Highlights (Steward actions already; typed action classes later).
- Moving the choice of what to fetch from the page to the server (then the rows can be Steward's): ideas backlog.

## Impact

No new tables. Decision B28 is updated: odds are on endpoints too.
