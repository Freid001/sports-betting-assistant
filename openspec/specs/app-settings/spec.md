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
Show API Costs (the template's General setting, off by default) SHALL put a small badge on every button that spends
API calls: Steward's cost for that button, number first ("~72 calls" for a learnt average), else the API's name.

Checked by: `football-page.test.js`, `live-ui.test.js`, `SettingsControllerTest` (the badges themselves: the template's `cost-badges.test.js`)

#### Scenario: On
- **WHEN** Show API Costs is on and Steward prices Look for Highlights at 1 GOAL API call
- **THEN** its button has a badge reading "1 call"

#### Scenario: Off
- **WHEN** Show API Costs is off
- **THEN** no button has a badge

### Requirement: Usage rows explain themselves
Each cost row in the usage boxes (GOAL API: teams, squads, fixtures, results; The Odds API: match result, extra
markets, bet window) SHALL be a link that opens the template's breakdown pop-up for that action (Steward's breakdown). Opening it SHALL spend no API calls.

Checked by: `settings-page.test.js` (the links), `OddsPlanTest` (the Odds API's lists), the template's `ui.test.js` (the pop-up)

#### Scenario: Squads breakdown
- **WHEN** the squads row reads "3 calls (max) per squads refresh"
- **THEN** it's a link that opens the "Squads Refresh" pop-up for the squads action

#### Scenario: Free to open
- **WHEN** the pop-up opens
- **THEN** no GOAL API call is made

#### Scenario: Odds API rows
- **WHEN** Extra Markets is on for favourites with Both Teams to Score and Over/Under Goals ticked, and Arsenal (a
  favourite) plays Chelsea in 3 days
- **THEN** the extra markets row opens 1 call under "Arsenal v Chelsea", and the bet window row opens Home / Draw /
  Away, both markets and the main goals line at essential priority, "4 credits"

### Requirement: Usage boxes from Steward
Settings' usage boxes SHALL show each API's bar, line and warnings as Steward reports them, and its usage level as
Steward judges it against the app's bands (The Odds API: 60 and 25 followed matches a month; GOAL API: 10 and 5 a day).

Checked by: `settings-page.test.js`

#### Scenario: Heading for empty
- **WHEN** Steward warns that The Odds API runs out around 24 Dec
- **THEN** that warning is under The Odds API's bar

#### Scenario: Level
- **WHEN** a followed match costs 23 credits on 500 a month
- **THEN** The Odds API box shows "High Usage" with "about 21 a month at 23 credits each" as its tooltip

### Requirement: Odds API rows are Steward's calls lists
The Odds API's usage rows (match result, extra markets, bet window) SHALL open Steward's calls lists of its endpoints,
built from the same lists Refresh Odds runs: one call per match for extra markets, with every market it asks.

Checked by: `OddsPlanTest`

#### Scenario: Extra markets for a favourite
- **WHEN** Extra Markets is on for favourites with Both Teams to Score and Over/Under Goals ticked, and Arsenal (a
  favourite) plays Chelsea in 3 days
- **THEN** the extra markets row opens 1 call, "Arsenal v Chelsea" with both markets, 2 credits
