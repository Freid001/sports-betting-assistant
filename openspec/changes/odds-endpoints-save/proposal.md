# Proposal

## Why

Every Odds API call already goes through Steward, which checks it, counts it, prices it and plans it. But the app still
saves the responses itself, after the call, and keeps its own in-memory timer for the free match list. So Steward's fetch
log doesn't know what's saved, a failed save still counts as fetched, and the 30-minute timer resets on every restart.
GOAL API's calls, Live Stats' included, already have Steward save and log them; The Odds API is the last one that doesn't.

## What Changes

- Each Odds API endpoint gets a saver: Steward saves the response with the fetch and logs it; a save that fails logs
  nothing. The parts that save today (Refresh Odds, extra markets, bet windows, the free match list) do it through those
  savers instead.
- "One match's odds" splits into two endpoints with the same path: **extra markets** (saved with the match's prices) and
  **bet-window odds** (saved under the window, with the window, such as `HT`, part of the call), so each has one saver and
  each reads properly in Steward's calls lists and fetch log.
- The free match list is due every 30 minutes by Steward's rule (`@Stale(after = "30m")`), kept across restarts; the
  forced refresh still fetches it whatever its age. Its window becomes "the next N days" in the call, not two times.
- Paid calls stay as today: every Refresh Odds press and every bet window buys fresh prices (the user's choice, 23 Dec).
  What's spent, what's saved and what the pages show don't change.
- **Fix:** an empty Refresh Odds response for an in-season competition no longer removes its saved matches that haven't
  kicked off (the app's rule: a failed or empty vendor answer never wipes saved data).

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `odds`: Odds API responses saved and logged by Steward; the free match list due by Steward's rule.

## Impact

- `vendor/theoddsapi/` (OddsEndpoints, OddsCalls, TheOddsApiOdds, new OddsSavers), `service/` (OddsRefresh, OddsExtras,
  OddsLive, OddsPlan's calls lists), `support/OddsCache` in tests. The odds tables don't change (no migration).

## Out of scope

- Skipping recently fetched paid prices (decided against: always fresh).
- The sports-in-season list keeps being read each refresh (it's free; a day's delay could miss a competition coming into
  season).
- Any Steward change.
