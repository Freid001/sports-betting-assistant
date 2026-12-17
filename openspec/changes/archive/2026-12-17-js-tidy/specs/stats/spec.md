## ADDED Requirements

### Requirement: Refresh costs from Steward's calls lists
Refresh Matches and Settings SHALL get each part's cost from Steward pricing that part's own calls list, the app saying
only which teams and competitions; no page SHALL pass Steward a count for a part that has a calls list.

Checked by: `StatsRefreshServiceTest`, `settings-page.test.js`, `regressions.test.js`

#### Scenario: Squads
- **WHEN** 44 teams in my competitions have games in the next 30 days and none of their squads is saved
- **THEN** Settings shows "44 calls (max) per squads refresh", priced by Steward from the squads calls list, and the page sent no units

#### Scenario: A saved season
- **WHEN** the Premier League's results are saved for this season
- **THEN** Steward's results list has 1 page for it (not up to 5), matching the app's own count
