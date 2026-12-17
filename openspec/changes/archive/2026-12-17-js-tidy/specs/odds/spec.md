## ADDED Requirements

### Requirement: Refresh Odds priced from calls lists
The Refresh Odds pop-up SHALL get Match Result's and Extra Markets' costs from Steward pricing their calls lists, not
from totals the page adds up.

Checked by: `football-page.test.js`

#### Scenario: Match result
- **WHEN** 6 competitions have games and the match result is 2 credits a competition
- **THEN** the Match Result box reads "12 credits", and the page sent no units
