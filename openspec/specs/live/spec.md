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
A live game SHALL refresh every `goal-api.refresh-minutes`. At half-time stats and commentary SHALL be read once. An abandoned game SHALL stop its calls, a suspended one SHALL be watched, and one never marked finished SHALL stop 2¼ hours after kick-off. Refreshing SHALL pause below `goal-api.reserve-calls` (50) left, and Clear Data SHALL forget the games held.

Checked by: `LiveServiceTest`

#### Scenario: Low on calls
- **WHEN** 40 calls are left today
- **THEN** live refreshing pauses and says why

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
Line-ups SHALL be fetched only when asked (not before 90 minutes before kick-off) and never again once saved. Highlights SHALL be looked for only when asked. The BBC page SHALL be found by both teams' names, checked only while live, at most 4 times 5 minutes apart.

Checked by: `LiveServiceTest`, `BbcScraperTest`

#### Scenario: Not covered
- **WHEN** BBC has no page for the game after 4 checks
- **THEN** it stops checking

### Requirement: Alerts
Goals, cards, penalties and the status changes SHALL be spotted as they happen. A goal ruled out SHALL NOT be celebrated, opening mid-game SHALL show nothing for what already happened, and a bet window SHALL be announced once its odds appear.

Checked by: `goal-alert.test.js`

#### Scenario: Ruled out
- **WHEN** the score goes from 1–0 back to 0–0
- **THEN** no goal alert sounds
