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
- **WHEN** GOAL API has 850 calls left after its reserve, a followed match costs 72, and Steward warns "GOAL API sent no usage headers lately"
- **THEN** the GOAL API box reads "11 more matches today" (Steward's usage level: what's left ÷ a match, worked out by Steward, not the page) with that warning under its bar

#### Scenario: A followed match, like a bet window
- **WHEN** Steward's likely data refresh of one game is 3 calls and a whole match 180 (60 refreshes every 2 minutes)
- **THEN** the GOAL API box reads "3 calls per data refresh (180 per match)", and clicking it lists the calls one refresh makes: Scores, Match stats, Running commentary (Checked by: `LiveRefreshCallsTest`)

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

### Requirement: Every cost in Settings is Steward's
Every cost Settings shows (the usage rows, the notes next to toggles, the Live Odds and Data Refresh notes) SHALL be
Steward's: a row from its calls list's total, a note from Steward's price of that action with the values the toggle
stands for. The page SHALL hold no prices, and SHALL ask again after a change is saved.

Checked by: `settings-page.test.js`, `regressions.test.js`, `OddsPlanTest`

#### Scenario: A market tile
- **WHEN** Steward prices `extra-markets` with `markets=btts` at 1 credit
- **THEN** Both Teams to Score's tile reads "· 1 credit", and the page has no "1 credit" of its own

#### Scenario: The match result row
- **WHEN** 12 competitions are switched on and Steward's match result list has 3 due calls of 2 credits
- **THEN** the row reads "6 credits per match result refresh", as its pop-up does

#### Scenario: After a toggle
- **WHEN** Both Teams to Score is ticked
- **THEN** the refresh options are saved before Steward is asked for the rows again

#### Scenario: Per match
- **WHEN** HT and 60 are the bet windows picked and each window's call is 3 credits in Steward's bet window list
- **THEN** the row reads "3 credits per bet window (6 per match)", the 6 being the list's total, and the Match Result
  tile reads the cost of one call in Steward's match result list ("· 2 credits per competition")

### Requirement: Usage boxes in the API keys' order
The usage boxes under the APIs card SHALL be in the same order as the API keys (required first: GOAL API, then The
Odds API).

Checked by: `settings-page.test.js`

#### Scenario: Required first
- **WHEN** Settings lists GOAL API (required) before The Odds API (optional)
- **THEN** the GOAL API Usage box comes first

### Requirement: Each plan's size is a setting
GOAL API's calls a day (`goal-api.daily-calls`, 1,000 free), The Odds API's credits a month
(`odds-api.monthly-credits`, 500 free) and the credits kept for bet windows (`odds-api.reserve-credits`, 20) SHALL be
read from `application.yaml`, so an upgraded plan is one line, not a code change.

Checked by: `GoalApiAllowanceTest`, `OddsApiAllowanceTest`

#### Scenario: An upgraded Odds API plan
- **WHEN** `odds-api.monthly-credits` is 20000
- **THEN** Steward's Odds API allowance is 20,000 credits a month

