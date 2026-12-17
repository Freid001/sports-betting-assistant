# Tasks

## 1. Action classes priced by their values
- [x] 1.1 Tests: `Odds`, `ExtraMarkets`, `BetWindow` cost a credit per market; `OddsPlan`'s lists unchanged
- [x] 1.2 `@CostEach String markets` on the three; their makers pass the markets

## 2. The page asks Steward
- [x] 2.1 `settings-page.test.js`: rows from `/calls` totals; tiles and notes from `/price`; saved before asking again
- [x] 2.2 `settings-page.js`: the prices and counts go; one debounced round after a change
- [x] 2.3 `regressions.test.js`: no credit or call prices in `settings-page.js`
- [x] 2.4 Refresh Odds pop-up: Steward's totals; What Fits as credits (`OddsPlanTest`, `football-page.test.js`)

## 3. Docs
- [x] 3.1 `docs/api-calls.md`, B31, `openapi.yaml`; build green; archive
