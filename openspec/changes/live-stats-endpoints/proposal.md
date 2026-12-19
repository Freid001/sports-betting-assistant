# Proposal

## Why

Every GOAL API call the app makes for stats, history, head to head, line-ups and highlights goes through a Steward
endpoint, which fetches it, saves it and logs it. Live Stats is the exception: nine places in the live code call GOAL API
directly, decide for themselves when a call is due, and save the answer themselves. Steward still counts those calls and
guards the allowance, but they don't appear in its fetch log or calls lists, and the app has two ways of fetching.

## What Changes

- Live Stats' five kinds of call become `GoalEndpoints` methods, each with a saver: today's games for a competition, one
  day's games for a competition (scores, minutes, status), a game's match stats, its goals/cards/subs (three calls), and
  its commentary.
- When they're due moves into Steward: today's list goes stale after 3 hours; a live game's stats and day list after the
  refresh minutes picked in Settings; commentary as often as Live Refresh (Live Commentary on); at half time nothing is due once its half-time read is
  in; a finished game's stats are never due again once its final stats are saved. The app gives these through its
  staleness policy.
- The live refresh asks Steward for what's due for each followed game instead of keeping its own clocks. Goals, cards
  and subs stay on demand (read when the score or stats say something new happened), fetched through their endpoints.
- What Live Stats shows, when it calls, and what each refresh costs stay the same. Each live refresh is still one Steward
  run under its settings, Post-Match and Look for Highlights are unchanged, and the pause at Steward's spare calls stays.
- Steward's calls list for GOAL API shows the live calls; its fetch log records them.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `live`: live calls are Steward endpoint calls, fetched, saved and logged by Steward, due by Steward's rules.

## Impact

- `service/Live*` (refresher, fixtures, timeline, commentary, state), `vendor/goalapi/GoalEndpoints`, `GoalCalls`,
  `GoalStaleness`, new live savers; the live tables are unchanged (no migration).
- `LiveServiceTest` (76 tests) keeps its FakeApi paths: the endpoints call the same paths through the same client.

## Out of scope

- The Odds API's freshness and saving (a separate change: `OddsEndpoints` has no `@Stale` or savers yet).
- New Steward features: its `StalenessPolicy` already lets the app say how fresh each call must be at run time. (One
  Steward fix was needed: an endpoint call inside an action now counts towards that action's run too, so a live
  refresh still learns what it costs.)
- `dueValues(...)` (Steward 0.16) and any change to what Live Stats shows or costs.
