## ADDED Requirements

### Requirement: Refreshes follow Steward's plan
Refresh Matches SHALL make exactly the calls Steward's plan says are due, and SHALL keep the saved data when an answer
fails or is empty.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Only what's due
- **WHEN** Premier League fixtures were fetched 2 hours ago (stale after 24 hours) and Championship's 30 hours ago
- **THEN** the refresh calls fixtures for the Championship only

#### Scenario: Empty answer
- **WHEN** GOAL API answers squads for Brentford with an empty list
- **THEN** Brentford's 25 saved players are kept

### Requirement: A game's end makes its data due
Before each refresh and estimate, the app SHALL publish `GameFinished` for each game that kicked off 2 hours or more
ago since its last check, and for each game of the last 3 days still without a result; only that game's league and its
two teams' data SHALL become due.

Checked by: `GameEndsTest`

#### Scenario: Arsenal v Chelsea
- **WHEN** Arsenal v Chelsea (PL) kicked off at 15:00 and the refresh starts at 17:30
- **THEN** PL's results, table and scorers and Arsenal's and Chelsea's squads are due, and ELC's are not

### Requirement: The first refresh on Steward is a normal one
On its first start on Steward's endpoints, the app SHALL carry its own last-refreshed times into Steward's fetch log,
once, and GameEnds SHALL look from the oldest of them.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Refreshed an hour ago
- **WHEN** PL's teams, fixtures, results and top scorers were last refreshed an hour ago, before the move
- **THEN** the estimate is 0 for teams, fixtures and results, and no call is made

