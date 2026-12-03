# Tasks: Value Check Model v3

**Input**: [spec.md](spec.md), [plan.md](plan.md) · Tests are written first in each phase. `[P]`: can run in parallel
(different files).

## Phase 1: Shin's method (US2, P1)

- [x] T001 [US2] Tests in `src/test/js/value-check.test.js`: Shin chances for 2.0/3.5/4.0, 1.25/6.0/15.0, 1.91/1.91,
      1.8/2.0 and a no-margin set (spec US2 1, 4, 5); the margin is still Π−1
- [x] T002 [US2] Tests: the long shot reads Fair Price (+4.4%), and home stays Good Value (+7.3%) (spec US2 2–3)
- [x] T003 [US2] `fairChances` by Shin's method in `src/main/resources/static/js/shared/football-data.js`
- [x] T004 [US2] Run the script tests. Fix any old test whose expected chances assumed the even split (update its
      numbers, noting why)

## Phase 2: Weighted games and confidence (US1, US3)

- [x] T005 [US3] Tests: weights at 0 / 30 / 107 / 200 / 365 days, and the weighted mean 1.86 (spec US3)
- [x] T006 [US1] Tests: 14 games each gives High, 6 v 25 gives Low, a game over 365 days is dropped (spec US1)
- [x] T007 [US3] Tests: venue rule over the year, any-venue fallback with ×1.15, profile still on the last 10
- [x] T008 [US3] `modelViews()` in `match/match-stats.js`, used by both the match page and `loadViews`
- [x] T009 [US3] Weighted mean in `value-check.js` `model()`. `MODEL_VERSION = '2026-12-03'`
- [x] T010 [US3] The match page's note: "N home games for X (last year, recent ones count most)"
- [x] T011 Run the script tests

## Phase 3: A team's games and season-only tables (Java)

- [ ] T012 [P] Tests in `FootballRepositoryTest`: a team's results reach back a year (past 30); a worked-out table and
      a competition's results ignore last season's games
- [ ] T013 `teamResults` (400 days, up to 120), and the season filter on `standingsJson` and the FINISHED list, in
      `repository/FootballRepository.java`

## Phase 4: History (US4)

- [ ] T014 [P] Tests in `GoalStatsTest`: `saveHistory` pages to last season's start, saves every finished game, marks
      complete only on reaching an older game or the last page, and keeps a partial run unmarked
- [ ] T015 [P] Tests in `StatsRefreshServiceTest`: History off by default; estimate per league; a league done costs 0;
      stops when calls left minus the reserve won't cover the next league
- [ ] T016 `GoalStats.saveHistory`, `HISTORY_PAGES`, and `Competitions.SEASON_GAMES`
- [ ] T017 `StatsRefreshService.Parts.history`, `run()` and `estimate()`. The controller takes `history`
- [ ] T018 [P] Tests in `football-page.test.js`: the History tile, its cost, per-league notes, greyed out when short
- [ ] T019 The History tile in the Refresh Matches pop-up (`pages/football-page.js`)

## Phase 5: Check and docs

- [ ] T020 Backtest v2 against v3 on a read-only copy of the database. Write the results into the spec (SC-002,
      SC-003). If v3 is worse, switch the weighting off (keep Shin's method) and say so
- [ ] T021 Fold the requirements into `specs/value-check.md` and `specs/stats.md`. Decision B12. README sections
- [ ] T022 The person runs `.\run test`. Fix anything red
- [ ] T023 Commit. Push when asked
- [ ] T024 First real History run: by the person, from the pop-up, with the cost shown. Its log line says how far back
      it reached
