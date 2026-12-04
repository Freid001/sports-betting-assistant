## MODIFIED Requirements

### Requirement: Refreshing
A live game SHALL refresh every `goal-api.refresh-minutes`. At half-time stats and commentary SHALL be read once. An
abandoned game SHALL stop its calls, a suspended one SHALL be watched, and one never marked finished SHALL stop 2¼
hours after kick-off. Refreshing SHALL pause at Steward's spare calls (`goal-api.reserve-calls`, 50), and Clear Data
SHALL forget the games held.

Checked by: `LiveServiceTest`

#### Scenario: Low on calls
- **WHEN** 51 calls are left today, 50 kept spare, and a refresh needs 2
- **THEN** nothing is called and it says "Paused: only 51 GOAL API calls left today (keeping 50 spare)."

## ADDED Requirements

### Requirement: A whole match fits
Following a game SHALL first check a whole match fits today: a refresh's likely calls for one game times the
refreshes in 2 hours, against what's left above the spare calls. If it doesn't fit, nothing SHALL be followed and it
SHALL say why.

Checked by: `LiveServiceTest`

#### Scenario: Doesn't fit
- **WHEN** a refresh every 5 minutes with commentary is likely 3 calls, and 90 are left with 50 spare
- **THEN** following is refused with "A full match needs about 72 GOAL API calls, 40 left today"

#### Scenario: Before anything is learnt
- **WHEN** fewer than 3 refreshes have run under the current settings
- **THEN** a refresh counts 3 calls a game with Live Commentary on, 2 without

### Requirement: What a match costs is shown
The live state SHALL answer a whole match's calls and how many more fit today (`matchCost`), and the follow button
SHALL say both.

Checked by: `LiveServiceTest`, `live-ui.test.js`

#### Scenario: The follow button
- **WHEN** a match costs about 72 calls and 11 more fit today
- **THEN** the ▶ button's tooltip ends "A full match: about 72 GOAL API calls · 11 more today"

### Requirement: Live refreshes are learnt
Each live refresh, its commentary included, SHALL be one Steward run recorded under its settings (e.g. "every 5 min,
commentary, 1 game") with every call it made. What's learnt SHALL only change estimates, never a setting.

Checked by: `LiveServiceTest`

#### Scenario: A refresh
- **WHEN** a followed game's refresh makes 4 calls
- **THEN** Steward records a run of 4 calls under "every 5 min, commentary, 1 game"
