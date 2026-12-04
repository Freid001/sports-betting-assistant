## MODIFIED Requirements

### Requirement: APIs card
An APIs card SHALL show each API's usage, how many more followed matches fit today (Steward's count, from the live
state's `matchCost`), and what Steward has noticed about the API (`/api/allowances`' warnings) under its bar; and the
odds options: bookmaker, extra markets and which live-odds markets each bet window fetches.

Checked by: `settings-page.test.js`, `OddsCacheServiceTest`

#### Scenario: Usage
- **WHEN** The Odds API has 120 of 500 credits used
- **THEN** its bar shows 120 of 500

#### Scenario: Steward's count and warnings
- **WHEN** GOAL API has 900 calls left, Steward says 11 more matches fit, and it warns "GOAL API sent no usage headers lately"
- **THEN** the GOAL API box reads "11 more matches today" with that warning under its bar

### Requirement: Configuration
Tournaments, leagues, league scorers, live refresh minutes, max games, reserve calls and GOAL API league ids SHALL come
from `application.yaml` records in `config/`. `goal-api.reserve-calls` SHALL be the calls Steward keeps spare on GOAL
API's allowance. The app SHALL be `sportsbetting.localhost:8517`.

Checked by: `PropertiesTest`, `GoalApiAllowanceTest`; the address by hand

#### Scenario: Reserve
- **WHEN** `goal-api.reserve-calls: 80`
- **THEN** Steward keeps 80 GOAL API calls spare, and live refreshing pauses there

## ADDED Requirements

### Requirement: Show API Costs
A General setting, Show API Costs, off by default, SHALL put a small badge on every button that spends API calls: its
cost, number first, when it's known ("~72 calls" for an average), else the API's name.

Checked by: `api-costs.test.js`, `SettingsServiceTest`, `SettingsControllerTest`

#### Scenario: On
- **WHEN** Show API Costs is on and Fetch Line-ups costs 1 GOAL API call
- **THEN** its button has a badge reading "1 call"

#### Scenario: Off
- **WHEN** Show API Costs is off
- **THEN** no button has a badge
