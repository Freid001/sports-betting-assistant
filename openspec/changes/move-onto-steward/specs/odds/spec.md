## MODIFIED Requirements

### Requirement: Quota
The quota SHALL come from Steward, caught up through the free sports call; an answer without credit numbers SHALL
cost what Steward counts.

Checked by: no test yet

#### Scenario: Start-up
- **WHEN** the app starts and the sports call says 481 credits left
- **THEN** Steward has 481 left before any odds are fetched

### Requirement: Live odds at bet windows
At each saved timeline point, the result and the bookmaker's goals markets SHALL be fetched exactly as ticked in
Settings, kept apart by point, as essential work (they may spend the reserve). An empty answer SHALL keep that
point's odds, a refused one SHALL say why, and a game with no saved odds SHALL be skipped without retrying.

Checked by: no test yet

#### Scenario: Low on credits
- **WHEN** 3 credits are left and a bet window needs 2
- **THEN** its odds are fetched, while optional work is refused
