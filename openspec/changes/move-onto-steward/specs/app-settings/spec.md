## MODIFIED Requirements

### Requirement: APIs card
An APIs card SHALL show each API's allowance from Steward (left, limit, when it resets, and any warnings) and the
odds options: bookmaker, extra markets and which live-odds markets each bet window fetches.

Checked by: no test yet

#### Scenario: Usage
- **WHEN** Steward has 380 of 500 Odds API credits left
- **THEN** its bar shows 120 of 500 used, resetting on the 1st

## ADDED Requirements

### Requirement: Show API costs
A General setting, off by default, SHALL show a badge with its cost line on every button that spends calls.

Checked by: no test yet

#### Scenario: On
- **WHEN** Show API costs is on and Refresh Odds would cost up to 24 credits with 380 left
- **THEN** the button's badge reads "up to 24 credits"
