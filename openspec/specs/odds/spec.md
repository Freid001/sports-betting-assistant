# odds Specification

## Purpose
The bookmaker's prices from The Odds API (500 credits a month), fetched as cheaply as possible and kept.

## Requirements

### Requirement: Refresh Odds
Refresh Odds SHALL fetch the match result for every match in the configured tournaments, skip tournaments without fixtures for free, list coming matches for free first, keep the extra markets and drop finished matches. A failed refresh SHALL keep the saved odds.

Checked by: `OddsCacheServiceTest`

#### Scenario: No fixtures
- **WHEN** the Nations League has no games in the next 30 days
- **THEN** it costs nothing and isn't asked for

### Requirement: One bookmaker at a time
The bookmaker (Sky Bet, Betway, Paddy Power or William Hill) SHALL be picked in Refresh Odds and kept on the server for the whole app, each bookmaker's prices kept separately. Off SHALL ask for no odds and disable Refresh Odds.

Checked by: `OddsCacheServiceTest`, `football-page.test.js`

#### Scenario: Switch
- **WHEN** Betway is picked after Sky Bet prices were saved
- **THEN** the Sky Bet prices are still there for when Sky Bet is picked again

### Requirement: Extra markets
Extra markets SHALL be ticked per market (each "up to N credits", with a total) for Off, ★ Favourites' matches or All. Only ticked, offered markets SHALL be fetched and replaced. They SHALL use the credits left and then stop, reporting failed matches and stopping on a rate limit.

Checked by: `OddsCacheServiceTest`, `football-page.test.js`

#### Scenario: Not offered
- **WHEN** corners are ticked and Sky Bet doesn't offer them
- **THEN** corners are greyed out and not asked for

### Requirement: Live odds at bet windows
At each saved timeline point, the result and the bookmaker's goals markets SHALL be fetched exactly as ticked in Settings, kept apart by point. An empty answer SHALL keep that point's odds, a refused one SHALL say why, and a game with no saved odds SHALL be skipped without retrying.

Checked by: `OddsCacheServiceTest`, `LiveOddsAtPointsTest`

#### Scenario: Empty answer
- **WHEN** the 60' fetch comes back empty
- **THEN** the 60' odds saved earlier are kept

### Requirement: Quota
The quota SHALL be read through the free sports call, and missing credit numbers SHALL count as zero.

Checked by: `OddsCacheServiceTest`

#### Scenario: No header
- **WHEN** an answer has no credits header
- **THEN** its cost is recorded as 0
