# match-page Specification

## Purpose
Everything needed to decide on one match (`/football/match/{id}`): best bets, every market, form and, during the
game, live stats.

## Requirements

### Requirement: Best Bets
The page SHALL list value outcomes from every market, best first, or "No Bet", with optional Fair Price bets apart, expected goals, confidence and the bookmaker's margin.

Checked by: `value-check.test.js`

#### Scenario: Nothing worth it
- **WHEN** no outcome returns +5% or more
- **THEN** Best Bets says No Bet

### Requirement: Markets
Every priced market for the picked bookmaker SHALL show each outcome once with Odds · Chance · Verdict, sorted by verdict, then chance, then bigger odds. Related markets SHALL share a table with a Type column, and long ones SHALL show 5 with Show All. Without odds it SHALL say how to get them, or "No odds found".

Checked by: `match-page.test.js`

#### Scenario: Goalscorers
- **WHEN** the anytime and first goalscorer markets have 40 players
- **THEN** one Goalscorer table with First / Anytime types shows the top 5 and Show All

### Requirement: Form and history
The page SHALL show form, league position, goals profile (better side bold), head to head and key players, and SHALL say when history is thin.

Checked by: `match-page.test.js`

#### Scenario: Thin history
- **WHEN** the home side has 3 home games saved
- **THEN** a note says the estimate rests on little data

### Requirement: Header and prediction
A finished game SHALL show its saved score and FT without being followed. The Prediction SHALL be settled at full time line by line, green ✓ or red ✗. An unknown id SHALL say not found.

Checked by: `match-page.test.js`

#### Scenario: Settled
- **WHEN** we predicted a home win and it ended 2–0
- **THEN** the result line is green ✓

### Requirement: Live Match and line-ups
Followed games SHALL get a Live Match card (Stats, Commentary, TV & Radio tabs moving together; ■ stops refreshing). Line-ups SHALL say "not out yet" until announced, then show starters, subs and missing players.

Checked by: `match-page.test.js`, `LiveServiceTest`

#### Scenario: Line-ups
- **WHEN** line-ups are announced 60 minutes before kick-off
- **THEN** each side shows 11 starters, the subs, then the missing players
