# stats Specification

## Purpose
Results, fixtures, tables, scorers and squads from GOAL API (1,000 calls a day), fetched only when due.

## Requirements

### Requirement: Only what's due
Refresh Matches SHALL fetch teams once a season, fixtures after 6 hours, and results only when a game has finished since the last fetch, for each tournament and only the domestic leagues its clubs need (off by default). A competition with no games coming SHALL cost only its teams and fixtures.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Nothing finished
- **WHEN** Refresh Matches runs again an hour later with no game finished
- **THEN** no results are fetched

### Requirement: Squads
Squads SHALL be fetched for teams playing within 2 weeks and kept for a month, and top scorers missing from their squads SHALL NOT be looked up.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Far fixture
- **WHEN** a team next plays in 20 days
- **THEN** its squad isn't fetched

### Requirement: Tables from saved results
League tables SHALL be worked out from saved results, level on points decided by goal difference then goals scored. A team's results SHALL come newest first.

Checked by: `StatsRefreshServiceTest`, `FootballRepositoryTest`

#### Scenario: Level on points
- **WHEN** two teams have 10 points, one +4 and one +2
- **THEN** the +4 team is above

### Requirement: Estimate and running
The Refresh Matches estimate SHALL count only what's due. A refresh SHALL run on the task executor, a second click SHALL NOT start another, and damaged answers SHALL count as empty.

Checked by: `StatsRefreshServiceTest`, `football-page.test.js`

#### Scenario: Double click
- **WHEN** Refresh Matches is clicked twice
- **THEN** one run happens

### Requirement: Head to head and crests
Head to head SHALL cost 1 call the first time a match is opened and be kept a week, and crests and flags SHALL be found and kept.

Checked by: `FootballStatsControllerTest`, `TeamLogoServiceTest`

#### Scenario: Reopened
- **WHEN** a match page is opened twice in a week
- **THEN** head to head is fetched once
