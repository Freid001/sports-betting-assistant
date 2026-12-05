## MODIFIED Requirements

### Requirement: A whole match fits
Following a game SHALL first ask Steward whether a whole match fits today (a refresh's likely calls for one game times
the refreshes in 2 hours, against what's left above the spare calls). If it doesn't fit, nothing SHALL be followed and
it SHALL say Steward's reason.

Checked by: `LiveServiceTest`

#### Scenario: Doesn't fit
- **WHEN** a refresh every 5 minutes with commentary is likely 3 calls, and 90 are left with 50 spare
- **THEN** following is refused with "A full match needs about 72 GOAL API calls, 40 left today"

#### Scenario: Before anything is learnt
- **WHEN** fewer than 3 refreshes have run under the current settings
- **THEN** a refresh counts 3 calls a game with Live Commentary on, 2 without

### Requirement: What a match costs is shown
The live state SHALL answer a whole match's calls and how many more fit today (`matchCost`), both Steward's, and the
follow button SHALL say both.

Checked by: `LiveServiceTest`, `live-ui.test.js`

#### Scenario: The follow button
- **WHEN** Steward says a match costs about 72 calls and 11 more fit today
- **THEN** the ▶ button's tooltip ends "A full match: about 72 GOAL API calls · 11 more today"
