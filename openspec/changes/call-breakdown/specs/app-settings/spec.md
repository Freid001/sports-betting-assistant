## ADDED Requirements

### Requirement: Usage rows explain themselves
In the GOAL API usage box, each Refresh Matches row's cost (teams, squads, fixtures, results) SHALL be a link that opens
the template's breakdown pop-up for that part. Opening it SHALL spend no API calls.

Checked by: `settings-page.test.js` (the links), the template's `ui.test.js` (the pop-up)

#### Scenario: Squads breakdown
- **WHEN** the squads row reads "3 calls (max) per squads refresh"
- **THEN** it's a link that opens the "Squads Refresh" pop-up for the squads action

#### Scenario: Free to open
- **WHEN** the pop-up opens
- **THEN** no GOAL API call is made
