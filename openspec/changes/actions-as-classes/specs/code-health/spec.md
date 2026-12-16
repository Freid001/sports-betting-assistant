## ADDED Requirements

### Requirement: Steward rules hold no code as text
The app's Steward annotations SHALL hold no expressions (no `"@bean..."`, no `#argument`), and every action SHALL be a
class implementing `StewardAction`; `Action.of(...)` SHALL NOT appear in `src/main`.

Checked by: `StewardRulesTest`

#### Scenario: An expression creeps back
- **WHEN** `GoalEndpoints` gets `@SaveWith("@goalStats.saveTeams(#league, #response)")`
- **THEN** `StewardRulesTest` fails naming `GoalEndpoints.teams`

#### Scenario: A value action
- **WHEN** a service declares `Action.of("goal-api", "lineups", Cost.each(1))`
- **THEN** `StewardRulesTest` fails naming the file
