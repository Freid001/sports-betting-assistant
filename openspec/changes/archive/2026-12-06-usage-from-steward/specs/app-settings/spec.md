## ADDED Requirements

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
