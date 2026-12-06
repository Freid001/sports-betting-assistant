# Proposal

## Why

Settings' two usage boxes still build their bar lines and work out Low / Medium / High in the page (`usageLevel`).
Once the template draws Steward's answers (`usage-box-from-steward`), the app only needs to say what a followed match
costs and its own bands.

## What Changes

- Both usage boxes pass Steward's allowance (`/api/allowances`) to the template's box: it draws the bar, the line
  ("… · resets 00:00", "… · resets on 1 Jan") and Steward's warnings, including "runs out early" and "keeps running
  out" (Steward 0.6). The Odds API's free usage call stays (it refreshes Steward's count from the API's headers).
- The level comes from Steward: `/api/allowances/level` with a followed match's cost and the app's bands (The Odds API:
  60 and 25 a month; GOAL API: 10 and 5 a day). The page's `usageLevel` goes.
- What the box says on the right ("11 more matches today") stays: Steward's room for a followed match.

## Out of scope

- The cost rows and their breakdowns (unchanged).

## Capabilities

### New Capabilities
(none)

### Modified Capabilities
- `app-settings`: the usage boxes draw Steward's answers.

## Impact

- `settings-page.js` (smaller), `settings-page.test.js`, `regressions.test.js` (the bar-line checks move to the
  template's tests); README unchanged (what the user sees is the same, plus Steward's new warnings).
