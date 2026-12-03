## MODIFIED Requirements

### Requirement: Fair chance
The bookmaker's fair chance SHALL be worked out by Shin's method, which takes more of the margin off long shots: the share z (0 ≤ z < 0.5) for which pᵢ = (√(z² + 4(1−z)πᵢ²/Π) − z) ÷ (2(1−z)) add up to 1, where πᵢ = 1/oddsᵢ and Π = Σπᵢ. Prices adding up to 100% or less SHALL be scaled evenly. The margin SHALL be Π − 1.

Checked by: `value-check-v3.test.js`

#### Scenario: Match result
- **WHEN** odds are 2.0 / 3.5 / 4.0
- **THEN** the fair chances are 48.7% / 27.4% / 23.9% and the margin is 3.6%

#### Scenario: A long shot nudged by the model
- **WHEN** odds are 1.25 / 6.0 / 15.0, the model says 60% / 20% / 20% and confidence is Medium
- **THEN** the 15.0 shot is 7.0%, returning +4.4%: Fair Price (it was +16.1%, Great Value)
- **AND** the draw is 18.2%, Good Value, and the favourite 74.9%, Small Cost

#### Scenario: No margin
- **WHEN** odds are 2.1 / 3.0, adding up to under 100%
- **THEN** the chances are 58.8% / 41.2%

### Requirement: Goals model
Expected goals SHALL come from a Poisson model of every finished game in the 365 days before kick-off, each weighted by e^(−0.0065 × days): the home side's home games and the away side's away games when both have 5+, else every game at any venue (home ×1.15, away ÷1.15). With shots covering 80%+ of a side's goals, scoring SHALL be half recent goals, half season shots × 0.105.

Checked by: `value-check-v3.test.js`, `value-check.test.js`

#### Scenario: Evenly matched
- **WHEN** both sides scored and conceded 1.5 a game over 10 games
- **THEN** home and away win are equally likely and the three add up to 100%

#### Scenario: Recent games count most
- **WHEN** a side scored 3, 1 and 0 in games 7, 60 and 200 days before kick-off
- **THEN** their weights are 0.96, 0.68 and 0.27, and its weighted average is 1.86 goals (plain average 1.33)

#### Scenario: A game over a year old
- **WHEN** a side's oldest game was 400 days before kick-off
- **THEN** it isn't used

### Requirement: Confidence
Confidence SHALL come from the number of games the model used for the side with fewer: 20+ Very High, 12+ High, 8+ Medium, 4+ Low, else Very Low.

Checked by: `value-check-v3.test.js`

#### Scenario: Thin
- **WHEN** the home side has 6 games and the away side 10
- **THEN** confidence is Low

#### Scenario: A full set
- **WHEN** each side has 14 games in the last year at the venue used
- **THEN** confidence is High, and a Great Value outcome suggests £10

#### Scenario: One side short
- **WHEN** one side has 6 games and the other 25
- **THEN** confidence is Low

## ADDED Requirements

### Requirement: Goals profile stays readable
The Goals profile on the match page SHALL show the last 10 games the model used, unweighted, and its note SHALL say when the model used more.

Checked by: `value-check-v3.test.js`, `match-stats.test.js`

#### Scenario: More than 10
- **WHEN** the model uses 15 home games for Arsenal
- **THEN** the profile shows the last 10 and the note says the value check uses all 15 from the last year, recent ones counting most
