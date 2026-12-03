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
An APIs card SHALL show each API's usage and the odds options: bookmaker, extra markets and which live-odds markets each bet window fetches.

Checked by: `settings-page.test.js`, `OddsCacheServiceTest`

#### Scenario: Usage
- **WHEN** The Odds API has 120 of 500 credits used
- **THEN** its bar shows 120 of 500

### Requirement: Clear keeps favourites
Clear Data SHALL keep favourites, and the Clear / Reset / Delete pop-ups SHALL say what the app's data is.

Checked by: `settings-page.test.js`

#### Scenario: Clear
- **WHEN** Clear Data runs
- **THEN** favourites are still set

### Requirement: Configuration
Tournaments, leagues, league scorers, live refresh minutes, max games, reserve calls and GOAL API league ids SHALL come from `application.yaml` records in `config/`. The app SHALL be `sportsbetting.localhost:8517`.

Checked by: `PropertiesTest`; the address by hand

#### Scenario: Reserve
- **WHEN** `goal-api.reserve-calls: 80`
- **THEN** live refreshing pauses below 80 calls left
