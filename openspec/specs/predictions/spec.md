# predictions Specification

## Purpose
Keeping the app honest: what it predicted is logged, settled from the result, and compared with the bookmaker.

## Requirements

### Requirement: Logged predictions
A prediction SHALL be saved per match and point, needing a match, a point and a kick-off. The pre-match one SHALL be updatable until kick-off and bet windows kept as first sent, coming back exactly as sent, with its result from its game once finished.

Checked by: `PredictionRepositoryTest`

#### Scenario: Kick-off passed
- **WHEN** a pre-match prediction is sent after kick-off
- **THEN** the one sent before kick-off is kept

### Requirement: Settled and scored
Logged bets SHALL settle from the score, and the report SHALL score our chances against the bookmaker's.

Checked by: `value-check.test.js`

#### Scenario: Over 2.5
- **WHEN** Over 2.5 was logged and it ended 2–1
- **THEN** it settles as won

### Requirement: Bets page and Model Accuracy
The Bets page SHALL show a card per day with that day's bets (filtered by competition and ★), or "No Bets", and Model Accuracy SHALL be a Card Table with Match Result, Calibration and Recommended Bets tabs and the model version in its footer.

Checked by: `bets-page.test.js`

#### Scenario: Nothing logged
- **WHEN** no predictions are logged
- **THEN** Model Accuracy says so
