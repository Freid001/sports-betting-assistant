## 1. Endpoints under the adapter

- [x] 1.1 `OddsEndpointsTest`: each method's path, parameters and declared cost against the fake server; sports and events free
- [x] 1.2 `OddsEndpoints`, `OddsCalls`; `TheOddsApiOdds` through them; `OddsCacheServiceTest`, `LiveOddsAtPointsTest` and the controller tests green unchanged

## 2. The rows from Steward

- [x] 2.1 Not done: the odds calls are chosen by the page when you press Refresh, so their Settings rows stay the app's own preview (`OddsBreakdowns`); moving the choice to the server is in the ideas backlog
- [x] 2.2 (with 2.1; Steward's calls written on a stand-in and `@ForEach` items, added for it, are ready for that move)

## 3. Wrap-up

- [x] 3.1 Decision B28 updated; `openspec validate --all --strict`; `.\run test` green
