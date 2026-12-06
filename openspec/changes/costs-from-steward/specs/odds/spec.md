## MODIFIED Requirements

### Requirement: Quota
The credits left SHALL be Steward's, which reads every answer's credit headers (credits left, used and the call's
cost) and catches up through the free sports call; an answer without credit numbers SHALL count as zero. An
out-of-credits answer (0 left in its headers) SHALL stop every odds call; a refused answer without credit numbers (a
bad key) SHALL NOT block the month.

Checked by: `OddsCacheServiceTest`, `OddsApiAllowanceTest`, `OddsCreditsTest`

#### Scenario: No header
- **WHEN** an answer has no credits header
- **THEN** its cost is recorded as 0

#### Scenario: Steward's count
- **WHEN** Steward has 300 credits left and an answer says 999
- **THEN** the odds parts say 300 left

#### Scenario: Out of credits
- **WHEN** The Odds API refuses a call with `x-requests-remaining: 0` and `x-requests-used: 500`
- **THEN** 0 credits are left and no more odds calls are sent, bet windows included

#### Scenario: Bad key
- **WHEN** a call is refused with no credit headers (an invalid key)
- **THEN** nothing is blocked: with the key fixed, the next call goes
