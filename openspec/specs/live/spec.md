# live Specification

## Purpose
Following today's games: live stats, commentary, line-ups, highlights, BBC and alerts, without wasting GOAL API calls.

## Requirements

### Requirement: Live answers in the app's format
Every Live Stats endpoint SHALL answer `{"data": ...}` (D21) with a record (`LiveAnswers`, not a map) and take typed request bodies (`Track`, `PostMatch`); errors SHALL be Problem Details: 404 for a game not known, 409 for line-ups asked too early, 503 when GOAL API doesn't answer.

Checked by: `LiveStatsControllerTest`, `ApiDocsTest`

#### Scenario: Unknown game
- **WHEN** the match page follows a game the app doesn't know
- **THEN** it gets a 404 whose `detail` says so

### Requirement: Following games
Today's games SHALL be ticked to follow, up to `goal-api.max-games`, kept after a restart, with unknown games ignored. A 3pm game ticked at 7am SHALL cost nothing until kick-off, and the games list SHALL be reused for 3 hours.

Checked by: `LiveServiceTest`

#### Scenario: Early tick
- **WHEN** a 3pm game is ticked at 7am
- **THEN** no call is made until 3pm

### Requirement: Refreshing
A live game SHALL refresh every `goal-api.refresh-minutes`. At half-time stats and commentary SHALL be read once. An
abandoned game SHALL stop its calls, a suspended one SHALL be watched, and one never marked finished SHALL stop 2¼
hours after kick-off. Refreshing SHALL pause at Steward's spare calls (`goal-api.reserve-calls`, 50), and Clear Data
SHALL forget the games held.

Checked by: `LiveServiceTest`

#### Scenario: Low on calls
- **WHEN** 51 calls are left today, 50 kept spare, and a refresh needs 2
- **THEN** nothing is called and it says "Paused: only 51 GOAL API calls left today (keeping 50 spare)."

### Requirement: Stats and xG
Stats SHALL include shots, on target, estimated xG, dangerous attacks, corners, possession, cards and players' shots on target. xG SHALL be estimated as 0.12 per shot inside the box, 0.035 outside and 0.76 per penalty, and SHALL be blank without the shot split.

Checked by: `LiveServiceTest`

#### Scenario: xG
- **WHEN** a side has 5 shots inside the box, 4 outside and 1 penalty
- **THEN** its xG is 0.6 + 0.14 + 0.76 = 1.50

### Requirement: Timeline and commentary
The timeline SHALL have kick-off, goals (scorer, assist, penalty), cards, shots, substitutions and full time in order, with stoppage time handled. A stats refresh SHALL read the commentary too, and only the feed behind a change SHALL be read again.

Checked by: `LiveServiceTest`

#### Scenario: Card
- **WHEN** the stats show a new yellow card
- **THEN** only the cards feed is read again

### Requirement: Line-ups, highlights and BBC
Line-ups SHALL be read once for a followed game, at its first refresh in play (whatever happened in it), and never again once saved; the match page SHALL have no button of its own for them. Highlights SHALL be looked for only when asked. The BBC page SHALL be found by both teams' names, checked only while live, at most 4 times 5 minutes apart.

Checked by: `LiveServiceTest`, `match-page.test.js`, `BbcScraperTest`

#### Scenario: Priced by Steward
- **WHEN** the Post-Match pop-up opens for a game whose result isn't saved, everything ticked
- **THEN** each part's cost is Steward's price (stats "2 calls" with the look-up, goals, cards and subs "3 calls",
  commentary "1 call") and the total is Steward's offer for `post-match?lookup=true&events=true&commentary=true` (6)

#### Scenario: Line-ups on ▶
- **WHEN** ▶ is pressed at 9' of a game with no goal, card or sub yet
- **THEN** its first refresh reads the line-ups (1 call) and the Players card shows them; later refreshes make no line-ups call

#### Scenario: Not covered
- **WHEN** BBC has no page for the game after 4 checks
- **THEN** it stops checking

### Requirement: Alerts
Goals, cards, penalties and the status changes SHALL be spotted as they happen. A goal ruled out SHALL NOT be celebrated, opening mid-game SHALL show nothing for what already happened, and a bet window SHALL be announced once its odds appear.

Checked by: `goal-alert.test.js`

#### Scenario: Ruled out
- **WHEN** the score goes from 1–0 back to 0–0
- **THEN** no goal alert sounds

### Requirement: A whole match fits
Following a game SHALL first ask Steward whether a whole match fits today (a refresh's likely calls for one game times
the refreshes in 2 hours, against what's left above the spare calls). If it doesn't fit, nothing SHALL be followed and
it SHALL say Steward's reason.

Checked by: `LiveServiceTest`

#### Scenario: Doesn't fit
- **WHEN** a refresh every 5 minutes with commentary is likely 3 calls, and 90 are left with 50 spare
- **THEN** following is refused with "A full match needs about 72 GOAL API calls, 40 left today"

#### Scenario: Before anything is learnt
- **WHEN** fewer than 3 refreshes have run under the current settings
- **THEN** a refresh counts 3 calls a game with Live Commentary on, 2 without

### Requirement: What a match costs is shown
The live state SHALL answer a whole match's calls and how many more fit today (`matchCost`), both Steward's, and the
follow button SHALL say both.

Checked by: `LiveServiceTest`, `live-ui.test.js`

#### Scenario: The follow button
- **WHEN** Steward says a match costs about 72 calls and 11 more fit today
- **THEN** the ▶ button's tooltip ends "A full match: about 72 GOAL API calls · 11 more today"

### Requirement: Live refreshes are learnt
Each live refresh, its commentary included, SHALL be one Steward run recorded under its settings (e.g. "every 5 min,
commentary, 1 game") with every call it made. What's learnt SHALL only change estimates, never a setting.

Checked by: `LiveServiceTest`

#### Scenario: A refresh
- **WHEN** a followed game's refresh makes 4 calls
- **THEN** Steward records a run of 4 calls under "every 5 min, commentary, 1 game"

### Requirement: Post-Match, highlights and line-ups are Steward runs
Post-Match Analysis, Look for Highlights and Fetch Line-Ups SHALL each run as their Steward action (post-match,
highlights, lineups): held and
refused when they don't fit, and recorded with every call they made, post-match under what was asked ("stats, events,
commentary") so its pop-up's price isn't mixed with it. Highlights already kept SHALL make no call and no run.

Checked by: `LiveServiceTest`

#### Scenario: Learnt
- **WHEN** a finished game Refresh Matches saved is read again for its stats only, then its highlights are looked for twice
- **THEN** a post-match run of 1 call is recorded under "stats", and one highlights run of 1 call

#### Scenario: Priced by Steward
- **WHEN** the Post-Match pop-up opens for a game whose result isn't saved, everything ticked
- **THEN** each part's cost is Steward's price (stats "2 calls" with the look-up, goals, cards and subs "3 calls",
  commentary "1 call") and the total is Steward's offer for `post-match?lookup=true&events=true&commentary=true` (6)

#### Scenario: Line-ups
- **WHEN** a game kicking off in 30 minutes has its line-ups fetched
- **THEN** a lineups run of 1 call is recorded

#### Scenario: Doesn't fit
- **WHEN** 52 calls are left, 50 kept spare, and Post-Match asks for stats, events and commentary (5 calls)
- **THEN** it's refused and no call is sent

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
