## MODIFIED Requirements

### Requirement: Quota
The credits left SHALL be Steward's, which reads every answer's credit headers and catches up through the free sports
call; an answer without credit numbers SHALL count as zero.

Checked by: `OddsCacheServiceTest`, `OddsApiAllowanceTest`, `OddsCreditsTest`

#### Scenario: No header
- **WHEN** an answer has no credits header
- **THEN** its cost is recorded as 0

#### Scenario: Steward's count
- **WHEN** Steward has 300 credits left and an answer says 999
- **THEN** the odds parts say 300 left

### Requirement: Live odds at bet windows
At each saved timeline point, the result and the bookmaker's goals markets SHALL be fetched exactly as ticked in
Settings, kept apart by point, as essential work: they may spend the 20 credits Steward keeps spare, which other odds
work may not. An empty answer SHALL keep that point's odds, a refused one SHALL say why, and a game with no saved odds
SHALL be skipped without retrying.

Checked by: `OddsCacheServiceTest`, `LiveOddsAtPointsTest`

#### Scenario: Empty answer
- **WHEN** the 60' fetch comes back empty
- **THEN** the 60' odds saved earlier are kept

#### Scenario: Low on credits
- **WHEN** 10 credits are left, 20 kept spare
- **THEN** a bet window's odds are fetched, while testing the live markets is refused ("kept spare")
