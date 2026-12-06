## MODIFIED Requirements

### Requirement: Squads
Squads SHALL be fetched for teams playing within 2 weeks, and fetched again only once the team has played since its
squad was saved; top scorers missing from their squads SHALL NOT be looked up.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Far fixture
- **WHEN** a team next plays in 20 days
- **THEN** its squad isn't fetched

#### Scenario: Not played since
- **WHEN** Brentford's squad was saved on 30 November and their last game was on 29 November
- **THEN** Refresh Matches on 5 December doesn't fetch it again (0 calls for it)

#### Scenario: Played since
- **WHEN** Peterborough's squad was saved on 30 November and they played on 5 December
- **THEN** the next Refresh Matches fetches it (1 call)
