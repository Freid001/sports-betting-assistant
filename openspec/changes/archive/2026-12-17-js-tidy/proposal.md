## Why

After moving prices to Steward, a few pages still hand Steward numbers they worked out, and some comments still
carry prices:

- Refresh Matches and Settings take each part's count from the app's `/api/football/stats/estimate` (e.g. 44 squads)
  and pass it to Steward as units.
- The Refresh Odds pop-up turns Steward's calls-list credit totals back into units (`allMarketsOption`), which only
  works because `Odds` and `ExtraMarkets` cost 1 a unit.
- Comments with prices ("2 credits each", "1 credit per market", "asks first, 1 call") that go stale when Steward's
  prices change; the off lines ("· 0 credits") hard-code the unit.
- `shared/football-data.js` is at 599 lines and `match/match-prediction.js` at 592: one more change breaks the size rule.

## What Changes

- Refresh Matches, Refresh Odds and Settings ask Steward to price each part from its own calls list (Steward's
  `price-calls-lists`: no units). The app's `@ForEach` values classes say which teams and competitions; the
  estimate keeps only what isn't a cost (History leagues, whether fixtures are known). `allMarketsOption`'s unit
  sums go.
- Before any fixtures are saved, the squads values class says "at most every club in my competitions" (as the
  estimate does now), so Steward's "up to" stays honest; nothing is fetched until the fixtures say which teams.
- Found while building: Steward counted a saved season's results as up to 5 pages until it had learnt otherwise.
  Steward gets `@Pages(expect = ...)` (the app says how many pages it expects: 1 once the season is saved).
- Comments say what's priced, not the price. Off lines take the unit from Steward's answer.
- `football-data.js` splits its Steward helpers (`costLine`, `offerFor`, usage) into `shared/steward-costs.js`;
  `match-prediction.js` moves its chart drawing out.

## Out of scope

- Changing any price or what a refresh fetches.
