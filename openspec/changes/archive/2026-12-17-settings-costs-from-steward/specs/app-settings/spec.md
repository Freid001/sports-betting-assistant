## ADDED Requirements

### Requirement: Every cost in Settings is Steward's
Every cost Settings shows (the usage rows, the notes next to toggles, the Live Odds and Data Refresh notes) SHALL be
Steward's: a row from its calls list's total, a note from Steward's price of that action with the values the toggle
stands for. The page SHALL hold no prices, and SHALL ask again after a change is saved.

Checked by: `settings-page.test.js`, `regressions.test.js`

#### Scenario: A market tile
- **WHEN** Steward prices `extra-markets` with `markets=btts` at 1 credit
- **THEN** Both Teams to Score's tile reads "· 1 credit", and the page has no "1 credit" of its own

#### Scenario: The match result row
- **WHEN** 12 competitions are switched on and Steward's match result list has 3 due calls of 2 credits
- **THEN** the row reads "6 credits per match result refresh", as its pop-up does

#### Scenario: After a toggle
- **WHEN** Both Teams to Score is ticked
- **THEN** the refresh options are saved before Steward is asked for the rows again
