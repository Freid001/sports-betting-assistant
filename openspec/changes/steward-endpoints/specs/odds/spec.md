## ADDED Requirements

### Requirement: Credits from Steward
The odds parts SHALL read the credits left from Steward's balance for The Odds API, with no count of their own.

Checked by: `OddsCacheServiceTest`

#### Scenario: Balance
- **WHEN** Steward's balance for odds-api has 300 remaining
- **THEN** Settings and the odds parts say 300 credits left
