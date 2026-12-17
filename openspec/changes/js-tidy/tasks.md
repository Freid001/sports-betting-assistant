## 1. Calls lists

- [ ] 1.1 Check each Refresh Matches part's calls list (`teams`, `fixtures`, `results`, `squads`) matches the estimate's due and fresh counts; the squads list covers "no fixtures yet"
- [ ] 1.2 Settings and Refresh Matches price parts without units (`calls=all` for Settings); estimate drops its per-part units
- [ ] 1.3 Refresh Odds prices `odds` and `extra-markets` from their calls lists; `allMarketsOption` keeps only the text

## 2. Tidy

- [ ] 2.1 Comments: no prices; off lines use Steward's unit
- [ ] 2.2 `shared/steward-costs.js` out of `football-data.js`; chart drawing out of `match-prediction.js`

## 3. Tests

- [ ] 3.1 JS: the pages send no units for these parts (fake Steward fails a request that has them)
- [ ] 3.2 Java: `StatsRefreshServiceTest`/`GoalEndpoints` calls lists equal the old estimate on the same data
- [ ] 3.3 `regressions.test.js`: no page passes a worked-out count for a part that has a calls list
