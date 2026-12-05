## MODIFIED Requirements

### Requirement: Show API Costs
Show API Costs (the template's General setting, off by default) SHALL put a small badge on every button that spends
API calls: Steward's cost for that button, number first ("~72 calls" for a learnt average), else the API's name.

Checked by: `SettingsServiceTest`, `SettingsControllerTest`, no test yet (badges from the template)

#### Scenario: On
- **WHEN** Show API Costs is on and Steward prices Look for Highlights at 1 GOAL API call
- **THEN** its button has a badge reading "1 call"

#### Scenario: Off
- **WHEN** Show API Costs is off
- **THEN** no button has a badge
