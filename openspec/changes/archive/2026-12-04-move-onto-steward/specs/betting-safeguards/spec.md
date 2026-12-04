## MODIFIED Requirements

### Requirement: Cost shown before spending
No API call SHALL be spent without the user first seeing the plan, calls or credits left, the limit, the reset time
and what the refresh will use; the numbers left SHALL be Steward's (it reads each API's own count), and a call Steward
refuses SHALL NOT be sent.

Checked by: `football-page.test.js`, `GoalApiAllowanceTest`, `OddsApiAllowanceTest`

#### Scenario: Refresh Matches
- **WHEN** Refresh Matches is opened with 583 calls left
- **THEN** the pop-up shows 417 of 1,000 used and each part's calls before anything is fetched

#### Scenario: Refused
- **WHEN** GOAL API has only its 50 spare calls left and a normal call is made
- **THEN** Steward refuses it and nothing is sent

## ADDED Requirements

### Requirement: Important work first
Work SHALL be ranked: bet-window odds essential (they may spend the 20 Odds API credits kept spare), Refresh Matches'
History optional (it stops at 20% of GOAL API's day left), everything else normal (it stops at the spare calls).

Checked by: `OddsCacheServiceTest`, `StatsRefreshServiceTest`

#### Scenario: History stops early
- **WHEN** History needs 4 GOAL API calls and 52 of 1,000 are left
- **THEN** it stops with "History stopped before PL: 4 GOAL API calls needed, 0 left for optional work"
