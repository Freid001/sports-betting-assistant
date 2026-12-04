## 1. Shin's method

- [x] 1.1 Tests: Shin chances for 2.0/3.5/4.0, 1.25/6.0/15.0, 1.91/1.91, 1.8/2.0 and a no-margin set (`value-check-v3.test.js`)
- [x] 1.2 Tests: the 15.0 shot reads Fair Price (+4.4%), and home stays Good Value (+7.3%)
- [x] 1.3 `fairChances` by Shin's method (`football-data.js`)

## 2. A year of weighted games

- [x] 2.1 Tests: weights, the weighted mean 1.86, High at 14 games, Low at 6 v 25, the venue rule, the profile on 10
- [x] 2.2 `modelViews()` in `match-stats.js` for the match page and `loadViews`; the weighted mean in `value-check.js`; version 2026-12-03
- [x] 2.3 All script tests green (259)

## 3. The database side

- [x] 3.1 Tests in `FootballRepositoryTest`: results go back past 30; tables and a competition's results are this season's only
- [x] 3.2 `teamResults` up to 120; season filter on `standingsJson`, the FINISHED list and `teamsPlayingIn`

## 4. History

- [x] 4.1 Tests in `GoalStatsTest`: pages to last season's start, marks complete only then, keeps a partial run unmarked
- [x] 4.2 Tests in `StatsRefreshServiceTest`: off by default, estimate per league, done costs 0, stops before the reserve
- [x] 4.3 `GoalStats.saveHistory`, `Competitions.seasonGames`, `StatsRefreshService` History part, controller `history`
- [x] 4.4 Tests and the History tick box in the Refresh Matches pop-up (all script tests green: 261)

## 5. Check and finish

- [x] 5.1 The person runs `.\run test` (the Java tests above haven't run yet); fix anything red (3 Dec: two compile slips fixed, then green)
- [x] 5.2 Backtest v2 against v3 on a read-only copy of the database; keep the weighting only if log loss is no worse (3 Dec: 251 games, 1X2 log loss 1.0538 → 1.0528, kept; `tools/backtest-model.py`). Long shots marked Great Value: needs saved odds, checked by the Shin scenario for now
- [x] 5.3 README: "How the value check works", the History cost; decision B13 (B12 went to OpenSpec)
- [x] 5.4 Archive this change (folds it into `openspec/specs`)
- [ ] 5.5 First real History run, by the person, from the pop-up with its cost shown (not code: on the to-do list)
