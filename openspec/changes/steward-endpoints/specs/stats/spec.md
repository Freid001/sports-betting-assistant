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
