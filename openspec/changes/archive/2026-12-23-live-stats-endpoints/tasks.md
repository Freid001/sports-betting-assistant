# Tasks

## 1. Endpoints and savers (calls through Steward; timing unchanged)

- [x] 1.1 `LiveEndpointsTest`: a live refresh of g1 leaves the day's games and g1's stats in Steward's fetch log, at the refresh time (fails: no such endpoints yet)
- [x] 1.2 Add `todaysGames`, `day`, `liveStats`, `goals`, `cards`, `subs`, `commentary` to `GoalEndpoints` and their paths to `GoalCalls` (`todaysGames` with `@Stale(after = "3h")`)
- [x] 1.3 One live saver, `GoalSavers.Live` (taking `ObjectFactory<LiveService>`), handing each answer back through `LiveCalls` to the live part that keeps it today; Spring builds it in the app, `support/GoalRefresh` registers it in tests
- [x] 1.4 Switch the nine `api.getJson(...)` calls to `endpoints.call(...).fetch()` (still made when the live code decides): `LiveService.loadFixtures`, `LiveFixtures.loadDay`, `LiveRefresher` (2), `LiveTimeline` (4), `LiveCommentary`
- [x] 1.5 `LiveServiceTest` green (one assertion made stricter: a live refresh's run now holds its line-ups call too, after Steward's runs-inside-runs fix); `LiveEndpointsTest` 1.1 green
- [x] 1.6 `LiveEndpointsTest`: an empty stats answer keeps the 12 saved shots, marked stale, and the stats stay due

## 2. Steward says when they're due

- [x] 2.1 `LiveEndpointsTest` for each due rule, back-dating the fetch log with `fetchedBefore`: every 5 minutes (15:04 not due, 15:05 due), today's games (11:59 / 12:00), half time, finished, commentary every minute, Data Refresh Off
- [x] 2.2 `LiveService.staleAfter(method, args)` with the rules from `LiveRefresher`, `LiveCommentary` and the kick-off checks, read under its lock; `GoalStaleness` asks it through `ObjectProvider<LiveService>` for the live endpoints
- [x] 2.3 The refresh applies the same rules before each call (Steward counts a never-fetched call as due whatever the policy says, so the live code checks first) and fetches through Steward; look-ups (Refresh Games, follow, Post-Match, a fixture id) fetch whatever the age; goals, cards and subs when `behind(...)` says so
- [x] 2.4 The inline checks become the rules (`refreshDue`, `statsWanted`, `LiveCommentary.dueNow`); `lastRefresh` and `lastCommentary` stay as the clocks they read; `LiveServiceTest` green with no assertion changed

## 3. Guard and tidy

- [x] 3.1 A source check (`LiveEndpointsTest.nothingCallsGoalApiAroundSteward`): no GOAL API call outside `vendor/goalapi` but Settings' Test Key
- [x] 3.2 Prune the live endpoints' fetch-log rows with the live data (games kept 14 days)
- [x] 3.3 README says Steward counts, saves and logs every GOAL API call, live ones included; decision B39 in `docs/decisions.md` (the `live` requirements fold into the specs when the change is archived)
- [x] 3.4 `.\run test` green, JS tests green, `openspec validate --all --strict`
