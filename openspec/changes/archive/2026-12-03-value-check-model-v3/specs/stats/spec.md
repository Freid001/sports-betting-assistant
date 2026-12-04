## MODIFIED Requirements

### Requirement: Tables from saved results
League tables SHALL be worked out from the competition's saved results of its current season (the one containing its newest saved result, from 1 July), level on points decided by goal difference then goals scored. A competition's results and its teams list SHALL be that season's too. A team's results SHALL come newest first, up to 120, from every season saved.

Checked by: `StatsRefreshServiceTest`, `FootballRepositoryTest`

#### Scenario: Level on points
- **WHEN** two teams have 10 points, one +4 and one +2
- **THEN** the +4 team is above

#### Scenario: Last season saved
- **WHEN** Spurs beat Arsenal 5–0 in April 2026 and Arsenal won 2–1 in September 2026
- **THEN** the table shows Arsenal played 1, won 1, and the 5–0 isn't in it

## ADDED Requirements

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
