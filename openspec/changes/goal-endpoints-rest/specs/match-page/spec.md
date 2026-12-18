## ADDED Requirements

### Requirement: Line-ups and highlights through Steward
Fetch Line-Ups and Look for Highlights SHALL be Steward endpoints: due until line-ups (or a video) are found and saved,
then never fetched again; an answer with nothing yet SHALL save nothing, so the next ask fetches again.

Checked by: `GoalEndpointsRestTest`, `LiveServiceTest`

#### Scenario: Asked again once out
- **WHEN** a game's line-ups were found and saved, and Fetch Line-Ups is pressed again
- **THEN** the saved line-ups show and no call is made

#### Scenario: Not out yet
- **WHEN** Fetch Line-Ups is pressed 50 minutes before kick-off and GOAL API's answer has no players
- **THEN** it says "not out yet", 1 call is spent, and the next press fetches again

#### Scenario: Highlights found
- **WHEN** Look for Highlights finds a video for a finished game
- **THEN** the video shows, and later looks show it without a call
