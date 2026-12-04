## MODIFIED Requirements

### Requirement: Refreshing
A live game SHALL refresh every `goal-api.refresh-minutes`. At half-time stats and commentary SHALL be read once. An
abandoned game SHALL stop its calls, a suspended one SHALL be watched, and one never marked finished SHALL stop 2¼
hours after kick-off. Refreshing SHALL pause when Steward can't take the next call (at its reserve), and Clear Data
SHALL forget the games held.

Checked by: no test yet

#### Scenario: Low on calls
- **WHEN** 40 calls are left today, 50 kept spare
- **THEN** live refreshing pauses and says why

## ADDED Requirements

### Requirement: How many more matches
The live page SHALL say how many more matches fit today under the current settings, from Steward.

Checked by: no test yet

#### Scenario: Learnt
- **WHEN** watching a match under "every 2 min, commentary" has cost about 81 calls and 262 are left
- **THEN** it reads "about 3 more matches today"
