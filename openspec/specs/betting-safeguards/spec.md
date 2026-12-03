# betting-safeguards Specification

## Purpose
What the app will and won't do, across every feature: it's a read-only research aid that follows the Betting
Framework, never spends API calls unseen, and never loses saved data to a vendor failure.

## Requirements

### Requirement: Read-only
The app SHALL NOT sign in to a bookmaker or place a bet. Verdicts SHALL be presented as estimates, with a responsible-gambling note and a UK helpline.

Checked by: review; the note by hand

#### Scenario: Best Bets
- **WHEN** a match shows Good Value on the home win
- **THEN** the app shows the verdict and a suggested stake, and offers no way to place it

### Requirement: Framework rules
The app SHALL follow the Betting Framework Spec: value means a return of +5% or better, and avoided markets (correct score, first goalscorer) SHALL never be recommended.

Checked by: `value-check.test.js`

#### Scenario: Avoided market
- **WHEN** first goalscorer returns +20%
- **THEN** it shows its verdict but isn't in Best Bets

### Requirement: Cost shown before spending
No API call SHALL be spent without the user first seeing the plan, calls or credits left, the limit, the reset time and what the refresh will use.

Checked by: `football-page.test.js`

#### Scenario: Refresh Matches
- **WHEN** Refresh Matches is opened with 583 calls left
- **THEN** the pop-up shows 417 of 1,000 used and each part's calls before anything is fetched

### Requirement: Saved, and never lost to a failure
Everything fetched SHALL be saved so pages load without calls, and a failed or empty vendor answer SHALL NOT wipe saved data.

Checked by: `OddsCacheServiceTest`, `StatsRefreshServiceTest`

#### Scenario: Failed refresh
- **WHEN** Refresh Odds gets a 500 from The Odds API
- **THEN** the odds already saved are still shown

### Requirement: No real calls in tests, keys via Settings
Tests SHALL use the fake server and never call a real API. API keys SHALL come from Settings only (`BettingApis`), never from config or files.

Checked by: `GoalApiClientTest`, `OddsApiClientTest`, `SettingsServiceTest`

#### Scenario: Key
- **WHEN** the GOAL API key is changed in Settings
- **THEN** the next call uses it with no restart, and no file holds it
