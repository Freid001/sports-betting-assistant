## MODIFIED Requirements

### Requirement: Cost shown before spending
No API call SHALL be spent without the user first seeing the plan, calls or credits left, the limit, the reset time
and what the work will use. Every cost, what's left and whether it fits SHALL be Steward's, in one wording (number
first, "1 call" / "75 calls" / "about 72 calls"), the same in a pop-up and on its button; a call Steward refuses SHALL
NOT be sent.

Checked by: `football-page.test.js`, `GoalApiAllowanceTest`, `OddsApiAllowanceTest`, no test yet (the cost answer)

#### Scenario: Refresh Matches
- **WHEN** Refresh Matches is opened with 583 calls left and 75 squads due
- **THEN** the pop-up shows 417 of 1,000 used and "Squads: 75 calls" from Steward's answer before anything is fetched

#### Scenario: Settings says the same
- **WHEN** Refresh Matches' pop-up says "Squads: 75 calls"
- **THEN** Settings' GOAL API Usage box says "75 calls per squads refresh" from the same answer

#### Scenario: One wording
- **WHEN** Look for Highlights costs 1 GOAL API call
- **THEN** its pop-up and its Show API Costs badge both say "1 call"

#### Scenario: Refused
- **WHEN** GOAL API has only its 50 spare calls left and a normal call is made
- **THEN** Steward refuses it and nothing is sent

## ADDED Requirements

### Requirement: Choices when work doesn't fit
When work doesn't fit, or would cross a priority's line, its pop-up SHALL offer Steward's choices, each with its cost:
All (when it fits), What Fits, Important Only (a plan's normal parts without its optional ones), Not Now. The chosen
work SHALL be checked again when it runs.

Checked by: no test yet

#### Scenario: Squads don't all fit
- **WHEN** Refresh Matches needs 6 + 6 + 75 calls and 60 are left above the 50 spare
- **THEN** it offers "What Fits: 60 calls" (Fixtures, Results and 48 squads) and "Not Now", but not All
