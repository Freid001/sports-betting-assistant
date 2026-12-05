# football-page Specification

## Purpose
The match list (`/football`): which upcoming matches in my tournaments have a price worth looking at.

## Requirements

### Requirement: Upcoming matches by day
The page SHALL list the configured tournaments' upcoming matches, one card per day, with crests or flags, from Refresh Matches (no odds needed). With nothing saved it SHALL say "No Upcoming Matches", with a button that opens Refresh Matches without a call.

Checked by: `football-page.test.js`, `StatsRefreshServiceTest`

#### Scenario: Before any odds
- **WHEN** Refresh Matches has saved Saturday's games and no odds exist
- **THEN** Saturday's card lists them with no prices

### Requirement: Prices and the Pick
Odds SHALL show as UK fractions in coloured badges, or returns for the stake entered (£5 / £10 / £20 / £50 or typed). The Pick column SHALL show the outcome that's 35%+ likely and at least a fair price, or "No Value".

Checked by: `football-page.test.js`

#### Scenario: Stake
- **WHEN** the stake is £10 and the home price is 2.0
- **THEN** the badge shows £20

### Requirement: Status
Status SHALL be the last column: Pre-Match, LIVE with minute and score for followed games, or FT with the saved score. A finished game SHALL show no prices, and a game GOAL API still marks live hours after it ended SHALL show FT. A game over by the clock with no score saved SHALL show FT with a dash and say to run Refresh Matches (scores come from that button, not by themselves).

Checked by: `football-page.test.js`

#### Scenario: Stuck live
- **WHEN** GOAL API still says LIVE 3 hours after kick-off
- **THEN** the list shows FT and the last score

#### Scenario: No score yet
- **WHEN** Peterborough United v Oxford United kicked off at 15:00, wasn't followed, and Refresh Matches hasn't run since
- **THEN** at 22:00 the list shows "FT –", its hover saying "Score not saved yet: run Refresh Matches."

### Requirement: Favourites and Watching
★ Favourites (clubs and countries, grouped by league, searchable) SHALL mark and filter their matches and survive a restart. Watching SHALL list only games followed live.

Checked by: `FavouritesControllerTest`, `favourites-ui.test.js`, `football-page.test.js`

#### Scenario: Filter
- **WHEN** Arsenal is a favourite and ★ is on
- **THEN** only Arsenal's matches are listed, each with a ★
