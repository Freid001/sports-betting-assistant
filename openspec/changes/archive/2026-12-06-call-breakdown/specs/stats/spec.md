## ADDED Requirements

### Requirement: One list of calls
Refresh Matches' GOAL API calls SHALL come from one list, worked out from saved data with no API calls, in the order a
refresh makes them (teams lists, fixtures, results, tables and top scorers per competition, then squads, soonest game
first). The estimate SHALL count from that list and a refresh SHALL make those calls.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Estimate matches the list
- **WHEN** a new season's teams list and 7-hour-old fixtures are the only due calls
- **THEN** the estimate's parts are teams 1, fixtures 1, results 0, squads 0 and a refresh makes exactly 2 calls

### Requirement: Steward checks what a refresh really costs
Each Refresh Matches part SHALL run as its declared Steward action, so Steward records what it really spent, and each
call SHALL run at its part's declared priority.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Recorded as its action
- **WHEN** a refresh fetches 1 teams list and 1 fixtures list
- **THEN** Steward has recorded a "teams" run of 1 call and a "fixtures" run of 1 (from 3 such runs, its declared-vs-learnt
  check warns when a part costs over a third more or less than declared: Steward's own tests)

### Requirement: Call breakdown
Each Refresh Matches part (teams, fixtures, results, squads) SHALL have a breakdown in the template's breakdown answer:
its calls from fresh, in order (a season's results page by page), each with a plain description, what it's for,
whether it's due now and, if not, why not ("saved after their last game"). Descriptions
SHALL NOT contain GOAL API's endpoint paths.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Squads soonest first
- **WHEN** Brentford (squad saved after its last game) and Peterborough (played since its squad was saved) play each
  other in 2 days and Oxford (no squad) plays in 3 days
- **THEN** the squads breakdown lists Brentford, Peterborough, Oxford in that order, Peterborough and Oxford due now and
  Brentford "saved: skipped now", with What Fits places 1 and 2 for the two due, and priority normal

#### Scenario: Results pages
- **WHEN** the Premier League's season isn't saved yet (up to 5 pages) and it has games in the next 30 days
- **THEN** the results breakdown has "Premier League · results, up to 5 pages", "Premier League · table" and
  "Premier League · top scorers", and the estimate's results part counts 7 for it

#### Scenario: No vendor paths
- **WHEN** any breakdown is answered
- **THEN** no description contains "/competitions/" or "/teams/"
