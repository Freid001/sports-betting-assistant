# Spec Delta

## MODIFIED Requirements

### Requirement: Odds calls are Steward endpoints
Every call to The Odds API SHALL go through `OddsEndpoints`, priced by the markets it asks for (1 credit each), with the
sports and events lists free. Steward SHALL save each response with the fetch and log it; a save that fails SHALL log
nothing. What's fetched and saved SHALL be as before, and nothing else SHALL call The Odds API (only its allowance's free
balance check).

Checked by: `OddsCacheServiceTest`, `OddsEndpointsTest`, `OddsSavingTest`

#### Scenario: Match odds
- **WHEN** Refresh Odds fetches the Premier League's match result and goals line from skybet for 30 days
- **THEN** Steward plans 1 call costing 2 credits, the prices are saved as before, and Steward's fetch log has the call

#### Scenario: Free lists
- **WHEN** the sports in season are read
- **THEN** Steward plans a call costing 0 credits

## ADDED Requirements

### Requirement: Extra markets and bet windows are separate calls
A match's extra markets and its bet-window odds SHALL be separate Odds API endpoints, each saved where it is today (the
match's prices; the window's prices), with the window part of a bet-window call, so Steward lists and logs them apart.

Checked by: `OddsSavingTest`, `OddsCacheServiceTest`

#### Scenario: Two calls for one match
- **WHEN** Arsenal v Spurs has its scorer markets fetched in Refresh Odds, then its HT bet window's match result
- **THEN** Steward's fetch log has one extra-markets call and one bet-window call for `HT`, and the HT prices are saved
  apart from the pre-match ones

### Requirement: The free match list every 30 minutes
The free list of upcoming matches SHALL be due once it's 30 minutes old, by Steward's fetch log, so a restart doesn't
list them again early; a refresh that forces it SHALL fetch it whatever its age. A competition that couldn't be listed
(refused, or out of season) SHALL be tried again next time.

Checked by: `OddsSavingTest`, `OddsCacheServiceTest` (the call at 10:31: no test yet)

#### Scenario: After a restart
- **WHEN** the Premier League's matches were listed at 10:00 and the app restarts at 10:10
- **THEN** listing at 10:15 makes no call, and listing at 10:31 makes 1 (free)

### Requirement: A failed or empty odds response keeps what's saved
When The Odds API refuses a call, the saved odds SHALL stay as they were and the call SHALL not be logged as fetched.
When Refresh Odds answers with no matches for a competition, its saved matches that haven't kicked off SHALL stay (the
refresh itself is saved, with no matches).

Checked by: `OddsSavingTest`, `OddsCacheServiceTest`

#### Scenario: Refused
- **WHEN** 12 Premier League matches have prices saved and Refresh Odds is refused with 429
- **THEN** the 12 matches and their prices are still there, and the call isn't in Steward's fetch log

#### Scenario: Empty
- **WHEN** 12 Premier League matches have prices saved and Refresh Odds answers 200 with no matches for it
- **THEN** the 12 matches and their prices are still there (today they'd be removed)
