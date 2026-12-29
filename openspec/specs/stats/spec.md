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
Squads SHALL be fetched for teams playing within 2 weeks, and fetched again only once the team has played since its
squad was saved; top scorers missing from their squads SHALL NOT be looked up.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Far fixture
- **WHEN** a team next plays in 20 days
- **THEN** its squad isn't fetched

#### Scenario: Not played since
- **WHEN** Brentford's squad was saved on 30 November and their last game was on 29 November
- **THEN** Refresh Matches on 5 December doesn't fetch it again (0 calls for it)

#### Scenario: Played since
- **WHEN** Peterborough's squad was saved on 30 November and they played on 5 December
- **THEN** the next Refresh Matches fetches it (1 call)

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
Head to head SHALL be a Steward endpoint: 1 call the first time a match is opened, then kept a week (`@Stale(after = "7d")`, from Steward's fetch log), and crests and flags SHALL be found and kept.

Checked by: `FootballStatsControllerTest`, `TeamLogoServiceTest`, `GoalEndpointsRestTest`

#### Scenario: Reopened
- **WHEN** a match page is opened twice in a week
- **THEN** head to head is fetched once

### Requirement: Crests through Steward
A competition's crests not saved yet SHALL be fetched through Steward's `teams` endpoint (the call Refresh Matches
makes), saved with its fetch and logged. The badge pictures are loaded by the browser from GOAL API's media site and
aren't API calls.

Checked by: `TeamLogoServiceTest`

#### Scenario: Crests before Refresh Matches
- **WHEN** the Premier League's teams aren't saved and the Football page asks for its crests
- **THEN** 1 call is made through Steward's `teams` endpoint, its teams are saved, and Steward's fetch log has it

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

### Requirement: Refreshes follow Steward's plan
Refresh Matches SHALL make exactly the calls Steward's plan says are due, and SHALL keep the saved data when an answer
fails or is empty.

Checked by: `StatsRefreshServiceTest`

#### Scenario: Only what's due
- **WHEN** Premier League fixtures were fetched 2 hours ago (stale after 24 hours) and Championship's 30 hours ago
- **THEN** the refresh calls fixtures for the Championship only

#### Scenario: Empty answer
- **WHEN** GOAL API answers squads for Brentford with an empty list
- **THEN** Brentford's 25 saved players are kept

### Requirement: A game's end makes its data due
Before each refresh and estimate, the app SHALL publish `GameFinished` for each game that kicked off 2 hours or more
ago since its last check, and for each game of the last 3 days still without a result; only that game's league and its
two teams' data SHALL become due.

Checked by: `GameEndsTest`

#### Scenario: Arsenal v Chelsea
- **WHEN** Arsenal v Chelsea (PL) kicked off at 15:00 and the refresh starts at 17:30
- **THEN** PL's results, table and scorers and Arsenal's and Chelsea's squads are due, and ELC's are not

### Requirement: Refresh costs from Steward's calls lists
Refresh Matches and Settings SHALL get each part's cost from Steward pricing that part's own calls list, the app saying
only which teams and competitions; no page SHALL pass Steward a count for a part that has a calls list.

Checked by: `StatsRefreshServiceTest`, `settings-page.test.js`, `regressions.test.js`

#### Scenario: Squads
- **WHEN** 44 teams in my competitions have games in the next 30 days and none of their squads is saved
- **THEN** Settings shows "44 calls (max) per squads refresh", priced by Steward from the squads calls list, and the page sent no units

#### Scenario: A saved season
- **WHEN** the Premier League's results are saved for this season
- **THEN** Steward's results list has 1 page for it (not up to 5), matching the app's own count
