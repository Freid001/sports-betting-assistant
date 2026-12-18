## MODIFIED Requirements

### Requirement: Head to head and crests
Head to head SHALL be a Steward endpoint: 1 call the first time a match is opened, then kept a week (`@StaleAfter("7d")`, from Steward's fetch log), and crests and flags SHALL be found and kept.

Checked by: `FootballStatsControllerTest`, `TeamLogoServiceTest`, `GoalEndpointsRestTest`

#### Scenario: Reopened
- **WHEN** a match page is opened twice in a week
- **THEN** head to head is fetched once

### Requirement: History
Refresh Matches SHALL offer History, off unless ticked, for each league it covers: last season's results and any missing games, read back to last season's start (at most 15 calls a league). The pop-up SHALL show each league's calls first, priced from Steward's calls list for History; a league whose history is complete SHALL cost 0 until the next season.

Checked by: `GoalStatsTest`, `StatsRefreshServiceTest`, `football-page.test.js`, `GoalEndpointsRestTest`

#### Scenario: Cost shown first
- **WHEN** nothing of the Premier League's last season is saved
- **THEN** History shows "Premier League (4 calls)", and nothing is fetched unless it's ticked

#### Scenario: A tournament at its own size
- **WHEN** History hasn't fetched the Euro (51 games), the World Cup (104) or the Nations League (about 184)
- **THEN** it counts 1, 2 and 2 calls for them, not 5 each (Checked by: `CompetitionsTest`)

#### Scenario: A new season
- **WHEN** the Premier League's history was completed last season and a new season has started
- **THEN** History is due again for it, and costs its pages

### Requirement: History stops safely
History SHALL be greyed out, and SHALL stop before a league, when the calls left less the live reserve don't cover it. A run cut short SHALL keep what it saved and stay unmarked, so it can be run again.

Checked by: `GoalStatsTest`, `StatsRefreshServiceTest`, `football-page.test.js`

#### Scenario: Not enough calls
- **WHEN** 52 calls are left, History needs 4 and 50 are kept for live games
- **THEN** History is greyed out: "Not enough calls left today: 52 left, 50 kept for live games"

#### Scenario: Cut short
- **WHEN** GOAL API fails on the second page
- **THEN** the first page's 100 games are kept and the league isn't marked done
