## ADDED Requirements

### Requirement: Odds calls are Steward endpoints
Every call to The Odds API SHALL go through `OddsEndpoints`, priced by the markets it asks for (1 credit each), with the
sports and events lists free; what's fetched and saved SHALL be as before.

Checked by: `OddsCacheServiceTest`, `OddsEndpointsTest`

#### Scenario: Match odds
- **WHEN** Refresh Odds fetches the Premier League's match result and goals line from skybet for 30 days
- **THEN** Steward plans 1 call costing 2 credits, and the prices are saved as before

#### Scenario: Free lists
- **WHEN** the sports in season are read
- **THEN** Steward plans a call costing 0 credits

### Requirement: The odds rows are Steward's calls lists
Settings' Refresh Odds and Refresh Markets rows SHALL open Steward's calls lists of those endpoints, reading as today.

Checked by: `OddsEndpointsTest`

#### Scenario: Refresh Odds
- **WHEN** the Premier League and Championship have odds switched on
- **THEN** the row lists "Premier League · match result" and "Championship · match result", grouped by competition
