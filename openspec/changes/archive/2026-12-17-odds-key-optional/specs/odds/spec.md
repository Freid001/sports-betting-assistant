## ADDED Requirements

### Requirement: Odds without a key
The Odds API key SHALL be optional: the app SHALL be set up with only the GOAL API key, and with no Odds key it SHALL
make no Odds API calls, keep saved odds, and show its odds buttons and Settings odds tiles off with "Add a key for The
Odds API in Settings to get odds".

Checked by: `SettingsServiceTest`, `TheOddsApiOddsTest`, `football-page.test.js`, `settings-page.test.js`

#### Scenario: GOAL key only
- **WHEN** storage is chosen and only the GOAL API key is saved
- **THEN** the app counts as set up, Refresh Odds is off with that line, and The Odds API gets no request

#### Scenario: Key added later
- **WHEN** an Odds key is then saved in Settings
- **THEN** Refresh Odds is on, with no restart
