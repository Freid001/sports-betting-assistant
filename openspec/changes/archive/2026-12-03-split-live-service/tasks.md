## 1. Safety net

- [x] 1.1 Run `.\run test` on the current code: green (after model v3's fixes; 3 Dec)
- [x] 1.2 Add `ClassSizeTest` (no main class over 600 lines), with `LiveService`, `OddsCacheService`, `FootballRepository` and `GoalStats` listed as known exceptions

## 2. Move one job at a time (each step: move, `.\run test` green, commit)

- [x] 2.1 `LiveState`: the in-memory maps, `save()`, `load()`, `prune()`, `onCleared` (in `service/`, package-private, beside `LiveService`: the parts use its package-private members, and `LiveServiceTest` stays unchanged; `lastRefresh` and `clock` stay on `LiveService`, which the test sets)
- [x] 2.2 `LiveCommentary`: `commentary`, `keepCommentary`, `commentaryMoments`, `phase` (plus `commentaryDue`, `quietHalfTime`; `LiveService` keeps one-line hand-offs for the test and the controller)
- [x] 2.3 `LiveLineups`: `lineups`, `fetchLineups`, `highlights`, `keepersFor` (already their own class, `GoalMedia`; `LiveService` only hands off to it: nothing to move)
- [x] 2.4 `LiveFixtures`: `loadDay`, `put`, `link`, `team`, `savedFixture`, `saveResult` and the id look-ups (`gameByAny`, `gameOf`, `fixtureOf`, `tournamentOf`, `eventId`, `followed`); `loadFixtures` stays on `LiveService` (public, the pop-up's)
- [x] 2.5 `LiveFollowing`: `addTracked`, `pickedUp`, `matchMinute`, `followedBy`, `resolveFollowing` (`track`, `follow`, `unfollow` stay on `LiveService`: public, and they start a refresh); with it `LiveTimeline`: `addEvents`, `behind`, `refreshOfficial` and GOAL API's feeds
- [x] 2.6 `LiveRefresher`: `refresh`, `active`, `kickOffDue`, `announce`, `loadStats`, snapshots (`tick` stays on `LiveService`: Spring schedules it on that bean; `unmatched` went to `LiveTimeline`)
- [x] 2.7 `LiveService` is now the facade (575 lines); drop it from the exceptions list

## 3. Finish

- [x] 3.1 Each new class under 600 lines; one lock strategy written down (today: `synchronized` on the service): in `LiveService`'s class comment
- [x] 3.2 Archive
