## 1. Endpoints under the adapter

- [ ] 1.1 `OddsEndpointsTest`: each method's path, parameters and declared cost against the fake server; sports and events free
- [ ] 1.2 `OddsEndpoints`, `OddsCalls`; `TheOddsApiOdds` through them; `OddsCacheServiceTest`, `LiveOddsAtPointsTest` and the controller tests green unchanged

## 2. The rows from Steward

- [ ] 2.1 Tests: Refresh Odds', Refresh Markets' and the bet window's rows read as today
- [ ] 2.2 `OddsLists`, `@ForEach`/`@With`/`@Describe` on the endpoints, the rows from Steward's calls lists; `OddsBreakdowns` removed

## 3. Wrap-up

- [ ] 3.1 Decision B28 updated; `openspec validate --all --strict`; `.\run test` green
