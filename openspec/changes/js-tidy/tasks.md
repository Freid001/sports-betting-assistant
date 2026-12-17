## 1. Calls lists

- [ ] 1.1 Check each Refresh Matches part's calls list (`teams`, `fixtures`, `results`, `squads`) matches the estimate's due and fresh counts; the squads list covers "no fixtures yet"
- [ ] 1.2 Settings and Refresh Matches price parts without units (`calls=all` for Settings); estimate drops its per-part units
- [x] 1.3 Refresh Odds prices `odds` and `extra-markets` from their calls lists; `allMarketsOption` keeps only the text

## 2. Tidy

- [x] 2.1 Comments: no prices; off lines use Steward's unit
- [x] 2.2 `shared/steward-costs.js` out of `football-data.js` (601 lines after 1.3; now 570)
- [ ] 2.3 Prediction maths out of `match-prediction.js` (592 lines)

## 3. Tests

- [ ] 3.1 JS: the pages send no units for these parts (Refresh Odds done: `football-page.test.js`; Refresh Matches and Settings to do)
- [ ] 3.2 Java: `StatsRefreshServiceTest`/`GoalEndpoints` calls lists equal the old estimate on the same data
- [ ] 3.3 `regressions.test.js`: no page passes a worked-out count for a part that has a calls list
