# app-settings Specification

## Purpose
The betting app's own settings in the template's Settings and Setup pages, and its configuration.

## Requirements

### Requirement: General rows and keys
General SHALL add Stake Bar, Animations and Sounds. There SHALL be two API keys (The Odds API, GOAL API), each tried before saving, with its ⓘ pop-up.

Checked by: `settings-page.test.js`, `SettingsServiceTest`

#### Scenario: Sounds off
- **WHEN** Sounds is turned off
- **THEN** goal alerts are silent

### Requirement: APIs card
An APIs card SHALL show each API's usage, how many more followed matches fit today (Steward's count, from the live
state's `matchCost`), and what Steward has noticed about the API (`/api/allowances`' warnings) under its bar; and the
odds options: bookmaker, extra markets and which live-odds markets each bet window fetches.

Checked by: `settings-page.test.js`, `OddsCacheServiceTest`

#### Scenario: Usage
- **WHEN** The Odds API has 120 of 500 credits used
- **THEN** its bar shows 120 of 500

#### Scenario: Each refresh priced from fresh
- **WHEN** the teams lists are already saved (Refresh Matches' pop-up would say 0 calls for teams) and there are 6 competitions
- **THEN** the GOAL API box still reads "6 calls per teams refresh": the box says what each refresh costs, as if nothing were saved

#### Scenario: Steward's count and warnings
- **WHEN** GOAL API has 900 calls left, Steward says 11 more matches fit, and it warns "GOAL API sent no usage headers lately"
- **THEN** the GOAL API box reads "11 more matches today" with that warning under its bar

### Requirement: Clear keeps favourites
Clear Data SHALL keep favourites, and the Clear / Reset / Delete pop-ups SHALL say what the app's data is.

Checked by: `settings-page.test.js`

#### Scenario: Clear
- **WHEN** Clear Data runs
- **THEN** favourites are still set

### Requirement: Configuration
Tournaments, leagues, league scorers, live refresh minutes, max games, reserve calls and GOAL API league ids SHALL come
from `application.yaml` records in `config/`. `goal-api.reserve-calls` SHALL be the calls Steward keeps spare on GOAL
API's allowance. The app SHALL be `sportsbetting.localhost:8517`.

Checked by: `PropertiesTest`, `GoalApiAllowanceTest`; the address by hand

#### Scenario: Reserve
- **WHEN** `goal-api.reserve-calls: 80`
- **THEN** Steward keeps 80 GOAL API calls spare, and live refreshing pauses there

### Requirement: Show API Costs
A General setting, Show API Costs, off by default, SHALL put a small badge on every button that spends API calls: its
cost, number first, when it's known ("~72 calls" for an average), else the API's name.

Checked by: `football-page.test.js`, `live-ui.test.js`, `SettingsControllerTest` (the badges themselves: the template's `cost-badges.test.js`)

#### Scenario: On
- **WHEN** Show API Costs is on and Look for Highlights costs 1 GOAL API call
- **THEN** its button has a badge reading "1 call"

#### Scenario: Off
- **WHEN** Show API Costs is off
- **THEN** no button has a badge
