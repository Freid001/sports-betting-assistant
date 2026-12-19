# Spec Delta

## ADDED Requirements

### Requirement: Live calls are Steward's
Every Live Stats call to GOAL API (today's games for a competition, one day's games, a game's match stats, its goals,
cards and subs, its commentary) SHALL be fetched, saved and logged by Steward, like the app's other GOAL API calls: each
SHALL be in Steward's fetch log with when it was made, and in Steward's GOAL API calls list. No live code SHALL call GOAL
API's paths itself.

Checked by: `LiveEndpointsTest`, `LiveServiceTest`

#### Scenario: One refresh, logged
- **WHEN** game g1 (Premier League, 19 Dec 2026) is live, followed, and refreshed at 15:05
- **THEN** Steward's fetch log has the day's games for league 39 on 2026-12-19 and g1's match stats, both at 15:05, and
  the live tables hold the same score, minute and stats the page shows

#### Scenario: Nothing called around Steward
- **WHEN** the app's source is searched for GOAL API's live paths (`/fixtures/{id}/statistics`, `/events`, `/cards`,
  `/substitutions`, `/commentary`, `/fixtures/date/`, `/leagues/{id}/fixtures`)
- **THEN** they appear only in the GOAL API calls class, not in the live code

### Requirement: Steward says when live calls are due
A live game's day list and match stats SHALL be due once they are older than the refresh minutes picked in Settings (or
`goal-api.refresh-minutes`), and today's games for a competition once they are 3 hours old. With Data Refresh Off, no
live call SHALL be due.

Checked by: `LiveEndpointsTest`

#### Scenario: Every 5 minutes
- **WHEN** Live Refresh is 5 minutes and g1's stats were fetched at 15:00 while it's live
- **THEN** they aren't due at 15:04 and are due at 15:05

#### Scenario: Today's games
- **WHEN** the Premier League's games for today were fetched at 09:00
- **THEN** they aren't due at 11:59 and are due at 12:01 (Refresh Games in the pop-up fetches them whatever their age)

### Requirement: Half time and full time
At half time, once a game's stats and commentary have been read, neither SHALL be due again until the second half
starts. Once a finished game's final stats are saved, its stats SHALL never be due again.

Checked by: `LiveEndpointsTest`

#### Scenario: Half time
- **WHEN** g1 reaches half time at 15:47 and its stats and commentary are read then
- **THEN** neither is due at 15:52 or 15:57, and both are due at the first refresh after the second half starts

#### Scenario: Finished
- **WHEN** g1 has finished and its final stats were saved at 16:55
- **THEN** its stats are never due again, and the next refresh makes no call for it

### Requirement: Commentary and events
A live game's commentary SHALL be due as often as Settings' Live Refresh (with Live Commentary on; every minute without
Settings). Its goals, cards and subs SHALL be read only when the score or the stats show something the saved timeline
doesn't have yet.

Checked by: `LiveEndpointsTest`, `LiveServiceTest`

#### Scenario: Commentary with the refresh
- **WHEN** Live Refresh is 5 minutes, Live Commentary is on, and g1's commentary was read at 15:20 while it's live
- **THEN** it isn't due at 15:24 and is due at 15:25

#### Scenario: A goal
- **WHEN** g1's score goes from 0-0 to 1-0 between two refreshes
- **THEN** that refresh reads its goals (1 call) and not its cards or subs

### Requirement: A failed or empty live answer keeps what's saved
When GOAL API answers a live call with an error or with no stats, the saved score, stats and timeline SHALL stay as
they were (stats marked stale, as today), and the call SHALL stay due so the next refresh tries again.

Checked by: `LiveEndpointsTest`

#### Scenario: No stats for a refresh
- **WHEN** g1 has 12 shots saved at 15:00 and GOAL API answers its 15:05 stats call with no stats
- **THEN** the page still shows 12 shots, marked stale, and the stats are due again at the 15:10 refresh
