## 1. Safety net

- [x] 1.1 Run `.\run test` on the current code: green (after model v3's fixes; 3 Dec)
- [ ] 1.2 Add `ClassSizeTest` (no main class over 600 lines), with `LiveService`, `OddsCacheService`, `FootballRepository` and `GoalStats` listed as known exceptions

## 2. Move one job at a time (each step: move, `.\run test` green, commit)

- [x] 2.1 `LiveState`: the in-memory maps, `save()`, `load()`, `prune()`, `onCleared` (in `service/`, package-private, beside `LiveService`: the parts use its package-private members, and `LiveServiceTest` stays unchanged; `lastRefresh` and `clock` stay on `LiveService`, which the test sets)
- [ ] 2.2 `LiveCommentary`: `commentary`, `keepCommentary`, `commentaryMoments`, `phase` (plus `commentaryDue`, `quietHalfTime`; `LiveService` keeps one-line hand-offs for the test and the controller)
- [ ] 2.3 `LiveLineups`: `lineups`, `fetchLineups`, `highlights`, `keepersFor`
- [ ] 2.4 `LiveFixtures`: `loadFixtures`, `loadDay`, `link`, `team`, `savedFixture`
- [ ] 2.5 `LiveFollowing`: `track`, `follow`, `unfollow`, `addTracked`, `pickedUp`
- [ ] 2.6 `LiveRefresher`: `tick`, `refresh`, `active`, `announce`, `unmatched`, snapshots
- [ ] 2.7 `LiveService` is now the facade; drop it from the exceptions list

## 3. Finish

- [ ] 3.1 Each new class under 600 lines; one lock strategy written down (today: `synchronized` on the service)
- [ ] 3.2 Archive
