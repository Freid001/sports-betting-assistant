## MODIFIED Requirements

### Requirement: Quota
The credits left SHALL be Steward's, which reads every answer's credit headers (credits left, used and the call's
cost) and catches up through the free sports call; an answer without credit numbers SHALL count as zero, and an
"out of credits" answer (401) SHALL mark the month used up.

Checked by: `OddsCacheServiceTest`, `OddsApiAllowanceTest`, `OddsCreditsTest`

#### Scenario: No header
- **WHEN** an answer has no credits header
- **THEN** its cost is recorded as 0

#### Scenario: Steward's count
- **WHEN** Steward has 300 credits left and an answer says 999
- **THEN** the odds parts say 300 left

#### Scenario: Out of credits
- **WHEN** The Odds API answers 401 with its out-of-credits message
- **THEN** 0 credits are left until the 1st of next month and no more odds calls are sent
