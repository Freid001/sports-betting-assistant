## Context

`GoalEndpoints` is a Steward-annotated interface implemented by `GoalCalls` (through the guarded `GoalApiClient`);
Steward wraps it, logs each fetch, and runs `@SaveWith` savers in the same transaction. Refresh Matches already reads
its parts' costs from Steward's calls lists (`RefreshBreakdowns`, B33).

## Decisions

1. **History's season rule is a `StalenessPolicy`**: the fetch log keys a call by league; a policy answers "due" when
   last season's start is after the saved fetch (a new season), else "never" once complete. *Instead of* a season
   parameter: GOAL API's results call has none.
2. **History's pages stop as now** (`@Pages(until = HistoryDone.class)`): a game older than last season, or the last
   page. A run cut short logs nothing, so it stays due (Steward's rule: a failed save leaves the call due).
3. **Line-ups and highlights save nothing when there's nothing yet** (no players; no video), so they stay due; once
   saved, `@StaleAfter("forever")`. The "line-ups aren't out this early" check stays in `GoalMedia` (before any call).
4. **The calls list as the actions they were** (`.as(History.class)`, `Lineups`, `Highlights`), so the pop-ups, prices
   and learnt costs keep their names; head to head lists as its own action (`HeadToHead`, 1 call).

## Risks / Trade-offs

- [History saved data from before this change has no fetch log row] → on first run, a league with its old refresh
  mark is noted as fetched (`StewardEndpoints.fetched(...)`, Steward's carry-over), so nothing is fetched again.
- [Head to head's week now counts from Steward's log, not the table's saved time] → the same moment for new saves; old
  rows are carried over the same way.

## Migration Plan

Carry-over at start-up as above; then the old marks are no longer read. Rollback: revert the commit (the old marks
are still there).
