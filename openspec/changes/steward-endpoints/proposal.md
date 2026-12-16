## Why

The app still works out by hand what Steward now does: which calls are due and why (`RefreshPlan`,
`RefreshBreakdowns`, `OddsBreakdowns`), the Odds API credits left (`OddsCredits`) and whether a whole match fits
(`LiveCosts`). With Steward's endpoints (0.12) and web API, the app should only describe its two APIs; Steward plans,
counts and explains.

## What Changes

- **GOAL API and The Odds API as Steward endpoints:** annotated HTTP interfaces in `vendor/goalapi` and
  `vendor/theoddsapi` (`@ForEach`, `@StaleAfter`, `@Pages`, `@With`, `@Cost`, `@SaveWith`, `@StepByStep`), one part at a
  time: fixtures, then squads and results, then odds (match result, extra markets, bet windows).
- **Refreshes from Steward's plans:** Refresh Matches and Refresh Odds ask Steward which calls are due and run them;
  the app's own due checks go.
- **Removed:** `RefreshPlan`, `RefreshBreakdowns`, `OddsBreakdowns`, `OddsCredits`, `LiveCosts`. Credits left come from
  `steward.balance("odds-api")`; a whole match's fit from a plan's confirmation; the usage rows' lists from Steward's
  calls lists (`/api/steward/actions/{action}/calls`).
- **Kept:** the two allowances, the two keys, the actions (`BettingActions`), the pages, the model, the value check.
- Takes over Steward's `api-endpoints` tasks 7.1–7.4.

## Capabilities

### Modified Capabilities
- `stats`: refreshes follow Steward's plan.
- `odds`: credits left from Steward's balance; odds calls as endpoints.

## Out of Scope

- Live's "A whole match fits" requirement is unchanged; only how it's worked out moves to Steward.
- Changing what the pages show, the value rule, or the cost limits.
- Any real API call while building: tests use `support/FakeServer` only.
- The BBC scraper (not an allowance).

## Impact

Needs Steward `web-api` and Quartermaster `use-steward-web-api`. Saved data and tables stay; no migration unless
`@SaveWith` needs a column (a new `V…` file, never an edited one).
