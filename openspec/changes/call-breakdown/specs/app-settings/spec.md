## ADDED Requirements

### Requirement: Usage rows explain themselves
Each cost row in the usage boxes (GOAL API: teams, squads, fixtures, results; The Odds API: match result, extra
markets, bet window) SHALL be a link that opens the template's breakdown pop-up for that action (Steward's breakdown). Opening it SHALL spend no API calls.

Checked by: `settings-page.test.js` (the links), `OddsBreakdownsTest` (the Odds API's lists), the template's `ui.test.js` (the pop-up)

#### Scenario: Squads breakdown
- **WHEN** the squads row reads "3 calls (max) per squads refresh"
- **THEN** it's a link that opens the "Squads Refresh" pop-up for the squads action

#### Scenario: Free to open
- **WHEN** the pop-up opens
- **THEN** no GOAL API call is made

#### Scenario: Odds API rows
- **WHEN** Extra Markets is on for favourites with Both Teams to Score and Over/Under Goals ticked, and Arsenal (a
  favourite) plays Chelsea in 3 days
- **THEN** the extra markets row opens 2 calls under "Arsenal v Chelsea", and the bet window row opens Home / Draw /
  Away, both markets and the main goals line at essential priority, "4 credits"

