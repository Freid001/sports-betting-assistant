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

### Requirement: Important work first
Work SHALL be ranked: bet-window odds essential (they may spend the 20 Odds API credits kept spare), Refresh Matches'
History optional (it stops at 20% of GOAL API's day left), everything else normal (it stops at the spare calls).

Checked by: `OddsCacheServiceTest`, `StatsRefreshServiceTest`

#### Scenario: History stops early
- **WHEN** History needs 4 GOAL API calls and 52 of 1,000 are left
- **THEN** it stops with "History stopped before PL: 4 GOAL API calls needed, 0 remaining for optional work"

### Requirement: Choices when work doesn't fit
When work doesn't fit, or would cross a priority's line, its pop-up SHALL offer Steward's choices, each with its cost:
All (when it fits), What Fits, Important Only (a plan's normal parts without its optional ones), Not Now. The chosen
work SHALL be checked again when it runs.

Checked by: no test yet

#### Scenario: Squads don't all fit
- **WHEN** Refresh Matches needs 6 + 6 + 75 calls and 60 are left above the 50 spare
- **THEN** it offers "What Fits: 60 calls" (Fixtures, Results and 48 squads) and "Not Now", but not All
