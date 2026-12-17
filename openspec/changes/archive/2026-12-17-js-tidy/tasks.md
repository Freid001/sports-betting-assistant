## 1. Calls lists

- [x] 1.1 Each Refresh Matches part's calls list (`teams`, `fixtures`, `results`, `squads`) matches the estimate's due and fresh counts; squads before any fixtures: "up to" every club (`TeamsPlayingSoon.atMost`, nothing fetched); results: a saved season expects 1 page (`@Pages expect = GoalStats.ResultsPages`, Steward's new rule)
- [x] 1.2 Settings (`calls=all`) and Refresh Matches price parts without units; the pages no longer read the estimate's per-part counts (the server keeps them for its own run and as the test's cross-check)
- [x] 1.3 Refresh Odds prices `odds` and `extra-markets` from their calls lists; `allMarketsOption` keeps only the text

## 2. Tidy

- [x] 2.1 Comments: no prices; off lines use Steward's unit
- [x] 2.2 `shared/steward-costs.js` out of `football-data.js` (601 lines after 1.3; now 570)
- [x] 2.3 Scorelines out of `match-prediction.js` into `match-scorelines.js` (592 lines; now 552)

## 3. Tests

- [x] 3.1 JS: the pages send no units for these parts (`football-page.test.js`, `settings-page.test.js`)
- [x] 3.2 Java: Steward's calls lists equal the estimate on the same data (`StatsRefreshServiceTest.stewardsListsCountWhatTheEstimateCounts`)
- [x] 3.3 `regressions.test.js`: no page passes a worked-out count for a part that has a calls list
