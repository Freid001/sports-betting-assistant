## ADDED Requirements

### Requirement: Usage rows explain themselves
In the GOAL API usage box, each Refresh Matches row's cost (teams, squads, fixtures, results) SHALL be a link that opens
the template's breakdown pop-up for that part. Opening it SHALL spend no API calls.

Checked by: no test yet

#### Scenario: Squads breakdown
- **WHEN** the squads row reads "3 calls (max) per squads refresh" and the person clicks it
- **THEN** a pop-up titled "Squads Refresh" lists the 3 teams by kick-off, with a "Normal priority" badge, 2 marked
  "due now" and 1 "saved: skipped now"

#### Scenario: Free to open
- **WHEN** the pop-up opens
- **THEN** no GOAL API call is made
