# Proposal: Settings Costs From Steward

## Why

Settings shows what each choice costs, and the page works every number out itself: the usage rows' counts (2 ×
competitions on, ticked markets × favourites' matches, ticks per bet window), the toggles' "· 1 credit" and "· 2
credits per competition", the Live Odds note's "N credits per bet window", Data Refresh's "2 calls per refresh". Only
the rows' final wording comes from Steward, priced from a count the page made. So the page has to know The Odds API's
and GOAL API's prices, and the rows can disagree with the lists they open (the match result row counts every
competition switched on; Steward's list and Refresh Odds count only those with games).

## What Changes

- **Usage rows** take their numbers from Steward's calls lists (`/api/allowances/actions/{action}/calls`: the due
  calls, each at its own cost), the same lists their pop-ups open and Refresh Odds runs.
- **Every cost next to a toggle** is Steward's price of that action with the values the toggle stands for
  (`/api/allowances/actions/{action}/price`): a market's "· 1 credit", Match Result's "· 2 credits per competition",
  Live Odds' "N credits per bet window", Data Refresh's and Commentary's calls per refresh.
- **A change is saved first**, then Steward is asked again, so the numbers follow what's saved.
- **The action classes whose cost depends on values say so**: `Odds`, `ExtraMarkets` and `BetWindow` take their
  `markets` (`@CostEach`); `LiveRefresh` already works its cost out.
- The page keeps no prices: no credit or call constants in `settings-page.js` (a regression test checks).
- **The Football page's Refresh Odds pop-up** takes Steward's totals of the same lists, and What Fits is sent as
  credits (`/api/football/refresh-odds?credits=`): the server fits the soonest matches in them.

## Capabilities

### Modified Capabilities
- `app-settings`: every cost shown in Settings comes from Steward.

## Impact

`static/js/pages/settings-page.js` and its tests, `regressions.test.js`, `model/actions/` (`Odds`, `ExtraMarkets`,
`BetWindow`), `OddsPlan` (lists use them), `docs/api-calls.md`, B31. Needs Steward's `prices-from-steward`.

**Out of scope:** the Football page's pop-ups (already priced from Steward's lists); the template's Show API Costs badges;
the GOAL API rows (their counts already come from the server's estimate).
