# Design

## Context

Live Stats is split into parts behind `LiveService` (one lock): `LiveFixtures` (today's games, a day's games),
`LiveRefresher` (the scheduled refresh, match stats), `LiveTimeline` (goals, cards, subs, and commentary when behind),
`LiveCommentary` (commentary every minute), `LiveState` (what's held, saved to the live tables). They call
`GoalApiClient.getJson(path)` directly in nine places and keep their own clocks (`lastRefresh`, `lastCommentary`,
half-time and kick-off checks). The client is guarded, so Steward counts every call, and each refresh already runs as a
`LiveRefresh` action so Steward learns its cost.

`GoalEndpoints` already covers Refresh Matches, head to head, line-ups and highlights, with savers (`@SaveWith`) and
one `StalenessPolicy` per Steward (`GoalStaleness`). Steward allows one policy, consulted per call at run time.

## Goals / Non-Goals

**Goals:** one way of fetching across the app; live calls in Steward's fetch log and calls list; the "when is it due"
rules in one place, readable as rules rather than spread across timers.

**Non-Goals:** changing what Live Stats shows, how often it calls, what it costs, or the pause at the spare calls;
changing the live tables; new Steward features. (Building it found one Steward fix: an endpoint call inside an action
counted only in its own run, so a live refresh would have learnt 0. Now a run inside another counts towards both.)

## Decisions

### 1. Seven live endpoints on `GoalEndpoints`

| Endpoint | Path (in `GoalCalls`) | Due |
|---|---|---|
| `todaysGames(league, date)` | `/leagues/{id}/fixtures?from&to` | `@Stale(after = "3h")` |
| `day(league, date)` | `/fixtures/date/{date}?leagueId` | the live policy (decision 3) |
| `liveStats(fixture)` | `/fixtures/{id}/statistics` | the live policy |
| `goals(fixture)`, `cards(fixture)`, `subs(fixture)` | `/events`, `/cards`, `/substitutions` | on demand: the app calls `fetch()` when the timeline is behind |
| `commentary(fixture)` | `/fixtures/{id}/commentary` | the live policy |

Look-ups that need an answer now (Refresh Games, following a game, Post-Match, a line-up's fixture id) use `fetch()`
(whatever its age); the scheduled refresh uses `fetchIfDue()`. Alternative considered: one generic `live(path)`
endpoint. Rejected: Steward's calls list and fetch log would show paths, not what was fetched.

### 2. One saver that hands the answer back

Steward resolves a `@SaveWith` saver when `GoalEndpoints` is registered (a registered instance, or in Spring a bean
built with its dependencies), before `LiveService` exists, and `LiveService` needs `GoalEndpoints`: a direct
dependency would be a cycle. So the live endpoints share one saver, `GoalSavers.Live`, taking an
`ObjectFactory<LiveService>` looked up only when an answer arrives. It hands the answer to `LiveCalls` (one method per
live call, used by the live parts), which returns it to the part that asked; that part keeps it exactly as today (the
game put, stats computed and the last good ones kept when GOAL API sends none, timeline events, bet-window points).
The same answer is handled differently by who asked (a live refresh keeps the last good stats and saves bet windows;
Post-Match saves HT and FT points), which is why the handling stays with the caller.

Alternative considered: a saver per endpoint doing the handling itself. Rejected: one endpoint's answer is handled two
ways depending on who asked, and the handling is the most tested code in Live Stats; moving it would risk it for no gain.

### 3. A live staleness policy, consulted through `GoalStaleness`

`GoalStaleness` stays Steward's one policy and asks `LiveService` (through `ObjectProvider<LiveService>`, looked up at
call time, so there's no cycle) for the live endpoints:

- `day`, `liveStats`: the refresh minutes (Settings, else `goal-api.refresh-minutes`) while the game is active; zero
  when a kick-off is due (the existing 1-minute retries for 10 minutes); `FOREVER` at a quiet half time, when finished
  with final stats saved, when stopped or stuck, and with Data Refresh Off.
- `commentary`: as often as Live Refresh while live with Live Commentary on (every minute without Settings); `FOREVER`
  at a quiet half time or with it off. It's due
  with the stats when the stats are due, so the Timeline and Stats tabs stay from the same moment (as today).

These read the same `LiveState` fields the timers read today, so the rules move without changing.

### 4. The refresh applies the rules Steward is told

`LiveRefresher.refresh()` keeps the reserve check and the one `LiveRefresh` run per refresh. The rules live in one place
(`refreshDue`, `statsWanted`, `LiveCommentary.dueNow`); Steward is told them through `LiveService.staleAfter`, and the
refresh applies the same ones before each call, then fetches through Steward. It can't leave the choice to
`fetchIfDue()`: Steward counts a call it has never fetched as due whatever the policy says, so a game first seen
suspended, or at a quiet half time, would get a call it shouldn't. Steward's view of what's due and what the app does
stay the same. `lastRefresh` and `lastCommentary` stay: they're the clocks the rules read.

### 5. Tests

`LiveServiceTest` keeps its FakeApi paths (the endpoints call the same paths through the same client). A new
`LiveEndpointsTest` checks the due rules by back-dating Steward's fetch log (`call(...).fetchedBefore(at)`), not by
waiting. A source check (like `StewardRulesTest`) fails if a live path appears outside `GoalCalls`.

## Risks / Trade-offs

- **Timing regressions** in the most delicate part of the app (half time, kick-off retries, stopped and stuck games).
  Mitigation: the existing 76 `LiveServiceTest` tests must stay green without changing what they assert; the rules move
  one at a time, each step green.
- **First run after the change**: the fetch log has no live rows, so each live call is due once. That's what a
  refresh would make anyway (only games being played are refreshed): no extra calls.
- **Fetch log growth**: about 7 rows per followed game. Small; pruning them with the live data after 14 days is a task.
- **Savers run under `LiveService`'s lock** (fetches happen inside its synchronized methods, on the same thread), so
  they need no locking of their own, as the parts today.
