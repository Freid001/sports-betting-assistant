# stats Specification

## Purpose
Results, fixtures, tables, scorers and squads from GOAL API (1,000 calls a day), fetched only when due.

## Requirements

### Requirement: Only what's due
Refresh Matches SHALL fetch teams once a season, fixtures after 6 hours, and results only when a game has finished since the last fetch, for each tournament and only the domestic leagues its clubs need (off by default). A competition with no games coming SHALL cost only its teams and fixtures.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Nothing finished
- **WHEN** Refresh Matches runs again an hour later with no game finished
- **THEN** no results are fetched

### Requirement: Squads
Squads SHALL be fetched for teams playing within 2 weeks and kept for a month, and top scorers missing from their squads SHALL NOT be looked up.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Far fixture
- **WHEN** a team next plays in 20 days
- **THEN** its squad isn't fetched

### Requirement: Tables from saved results
League tables SHALL be worked out from the competition's saved results of its current season (the one containing its newest saved result, from 1 July), level on points decided by goal difference then goals scored. A competition's results and its teams list SHALL be that season's too. A team's results SHALL come newest first, up to 120, from every season saved.

Checked by: `StatsRefreshServiceTest`, `FootballRepositoryTest`

#### Scenario: Level on points
- **WHEN** two teams have 10 points, one +4 and one +2
- **THEN** the +4 team is above

#### Scenario: Last season saved
- **WHEN** Spurs beat Arsenal 5–0 in April 2026 and Arsenal won 2–1 in September 2026
- **THEN** the table shows Arsenal played 1, won 1, and the 5–0 isn't in it

### Requirement: Estimate and running
The Refresh Matches estimate SHALL count only what's due. A refresh SHALL run on the task executor, a second click SHALL NOT start another, and damaged answers SHALL count as empty.

Checked by: `StatsRefreshServiceTest`, `football-page.test.js`

#### Scenario: Double click
- **WHEN** Refresh Matches is clicked twice
- **THEN** one run happens

### Requirement: Head to head and crests
Head to head SHALL cost 1 call the first time a match is opened and be kept a week, and crests and flags SHALL be found and kept.

Checked by: `FootballStatsControllerTest`, `TeamLogoServiceTest`

#### Scenario: Reopened
- **WHEN** a match page is opened twice in a week
- **THEN** head to head is fetched once

### Requirement: Stats answers are records
The stats endpoints (`/api/football/data/...`, `/api/football/teams/...`, `/api/football/stats/estimate`) SHALL answer records in `{"data": ...}` (`StatsAnswers`, `StatsRefreshService.Estimate`) with the names the match page reads (`utcDate`, `homeTeam`, `score.fullTime`, `playedGames`...), lists in `data.items`, and nothing saved yet SHALL be a 404 Problem Detail saying to Refresh Matches.

Checked by: `FootballStatsControllerTest`, `StatsAnswersTest`, `match-stats.test.js`

#### Scenario: A squad
- **WHEN** Arsenal's squad is saved with Bukayo Saka (Offence)
- **THEN** `/api/football/data/teams/57/squad` answers `{"data": {"items": [{"id": ..., "name": "Bukayo Saka", "position": "Offence", ...}]}}`

#### Scenario: Not saved yet
- **WHEN** the Premier League table isn't saved
- **THEN** `/api/football/data/competitions/PL/standings` answers 404 with "Nothing saved yet: Refresh Matches"

### Requirement: History
Refresh Matches SHALL offer History, off unless ticked, for each league it covers: last season's results and any missing games, read back to last season's start (at most 15 calls a league). The pop-up SHALL show each league's calls first, and a league already fetched SHALL cost 0.

Checked by: `GoalStatsTest`, `StatsRefreshServiceTest`, `football-page.test.js`

#### Scenario: Cost shown first
- **WHEN** nothing of the Premier League's last season is saved
- **THEN** History shows "Premier League (4 calls)", and nothing is fetched unless it's ticked

### Requirement: History stops safely
History SHALL be greyed out, and SHALL stop before a league, when the calls left less the live reserve don't cover it. A run cut short SHALL keep what it saved and stay unmarked, so it can be run again.

Checked by: `GoalStatsTest`, `StatsRefreshServiceTest`, `football-page.test.js`

#### Scenario: Not enough calls
- **WHEN** 52 calls are left, History needs 4 and 50 are kept for live games
- **THEN** History is greyed out: "Not enough calls left today: 52 left, 50 kept for live games"

#### Scenario: Cut short
- **WHEN** GOAL API fails on the second page
- **THEN** the first page's 100 games are kept and the league isn't marked done
