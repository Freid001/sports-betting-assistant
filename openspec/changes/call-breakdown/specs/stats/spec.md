## ADDED Requirements

### Requirement: One list of calls
Refresh Matches' GOAL API calls SHALL come from one list, worked out from saved data with no API calls, in the order a
refresh makes them (teams lists, fixtures, results, tables and top scorers per competition, then squads, soonest game
first). The estimate SHALL count from that list and a refresh SHALL make those calls.

Checked by: no test yet

#### Scenario: Estimate matches the list
- **WHEN** the list has 6 due calls for teams, fixtures, results and squads together
- **THEN** the estimate's parts add up to 6 and a refresh makes 6 calls

### Requirement: Steward checks what a refresh really costs
Each Refresh Matches part SHALL run as its declared Steward action, so Steward records what it really spent, and each
call SHALL run at its part's declared priority.

Checked by: no test yet

#### Scenario: More than declared
- **WHEN** the results part is declared at 7 calls and three refreshes in a row each make 10
- **THEN** the GOAL API box shows "Possibly \"results\" costs about 10 calls, not 7 as declared."

### Requirement: Call breakdown
Each Refresh Matches part (teams, fixtures, results, squads) SHALL have a breakdown in the template's breakdown answer:
its calls from fresh, in order, each with a plain description, what it's for and whether it's due now. Descriptions
SHALL NOT contain GOAL API's endpoint paths.

Checked by: no test yet

#### Scenario: Squads soonest first
- **WHEN** Peterborough (no squad saved) plays in 2 days, Brentford (squad saved after its last game) in 2 days and
  Oxford (no squad) in 3 days
- **THEN** the squads breakdown lists Peterborough, Brentford, Oxford in that order, Peterborough and Oxford due now and
  Brentford "saved: skipped now", with What Fits places 1 and 2 for the two due, and priority normal

#### Scenario: Results pages
- **WHEN** the Premier League's season isn't saved yet (up to 5 pages) and it has games in the next 30 days
- **THEN** the results breakdown has "Premier League · results, up to 5 pages", "Premier League · table" and
  "Premier League · top scorers", and the estimate's results part counts 7 for it

#### Scenario: No vendor paths
- **WHEN** any breakdown is answered
- **THEN** no description contains "/competitions/" or "/teams/"
