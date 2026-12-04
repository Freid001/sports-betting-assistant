## MODIFIED Requirements

### Requirement: Cost shown before spending
No API call SHALL be spent without the user first seeing what's left, the limit, the reset time and what it will
use, with the numbers from Steward; a call Steward refuses SHALL NOT be sent.

Checked by: no test yet

#### Scenario: Refresh Matches
- **WHEN** Refresh Matches is opened with 583 calls left
- **THEN** the pop-up shows 417 of 1,000 used and each part's calls before anything is fetched

#### Scenario: Refused
- **WHEN** Refresh Odds needs up to 24 credits and 10 are left
- **THEN** nothing is sent, and the pop-up says "up to 24 credits needed, 10 left until it resets"
