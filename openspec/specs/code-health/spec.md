# code-health Specification

## Purpose
Rules that keep the code easy to change: small classes with one job each, and one way to run SQL, in one place.

## Requirements

### Requirement: Classes stay small
No main Java class SHALL be over 600 lines, except those listed in the test as still to be split, and that list SHALL only shrink. It's empty since December 2026.

Checked by: `ClassSizeTest`

#### Scenario: A class grows too big
- **WHEN** a change makes `LiveRefresher` 650 lines
- **THEN** `ClassSizeTest` fails naming it and its size

#### Scenario: The list shrinks
- **WHEN** `LiveService` is split and drops to 120 lines
- **THEN** it's taken off the exceptions list, and adding a class to the list again needs a decision entry

### Requirement: Page scripts stay small
No page script (`static/js`) SHALL be over 600 lines; a big one is split into parts loaded before it (as `live.js` and `value-check.js` were).

Checked by: `regressions.test.js`

#### Scenario: A script grows too big
- **WHEN** a change makes `match-page.js` 640 lines
- **THEN** the regression test fails naming it and its size

### Requirement: One answer format
Every `/api` URL SHALL answer Quartermaster's format, `{"data": ..., "meta": ...}` (`ApiAnswer`, its D21) in camelCase, with a list in `data.items`; none is left to move, and the test's still-to-move list SHALL stay empty unless a decision says otherwise.

Checked by: `ApiDocsTest`

#### Scenario: Hand-built JSON
- **WHEN** a new endpoint answers `ResponseEntity<String>` or a `List`
- **THEN** `ApiDocsTest` fails naming it

#### Scenario: Errors
- **WHEN** a Live Stats game isn't known
- **THEN** it's a 404 Problem Detail (`detail` says why), not a hand-built `{"message"}`

### Requirement: SQL only in repositories, through JdbcClient
All SQL SHALL be in `@Repository` classes using Spring's `JdbcClient`, and no other class SHALL call `store.update`, `store.query` or `store.first`.

Checked by: `SqlPlacementTest`

#### Scenario: SQL in a service
- **WHEN** a service adds `store.query("SELECT ...")`
- **THEN** `SqlPlacementTest` fails naming the service and the line

### Requirement: Steward rules hold no code as text
The app's Steward annotations SHALL hold no expressions (no `"@bean..."`, no `#argument`), and every action SHALL be a
class implementing `StewardAction`; `Action.of(...)` SHALL NOT appear in `src/main`.

Checked by: `StewardRulesTest`

#### Scenario: An expression creeps back
- **WHEN** `GoalEndpoints` gets `@SaveWith("@goalStats.saveTeams(#league, #response)")`
- **THEN** `StewardRulesTest` fails naming `GoalEndpoints.java`

#### Scenario: A value action
- **WHEN** a service declares `Action.of("goal-api", "lineups", Cost.each(1))`
- **THEN** `StewardRulesTest` fails naming the file

### Requirement: Every API call goes through Steward's endpoints
Only the endpoints' classes (`GoalCalls`, `OddsCalls`) SHALL send requests to GOAL API or The Odds API, so Steward
plans, counts, saves and logs each, and nothing SHALL call those classes' helpers around Steward's proxy. The named
exceptions: the two clients themselves, Settings' Test Key, the GOAL API debug tool (absent when deployed) and The Odds
API's free balance check. The BBC scraper isn't an API with an allowance and isn't checked.

Checked by: `ThroughStewardTest`

#### Scenario: A shortcut creeps back
- **WHEN** `GoalStats` saves a competition's teams with `GoalCalls.teams(api, code)`
- **THEN** `ThroughStewardTest` fails naming `vendor/goalapi/GoalStats.java`

### Requirement: One way to save an API's answer
Every endpoint that brings back data SHALL name its saver (`@SaveWith`), so Steward saves it with the fetch, and none
SHALL save inside its call. Not kept: the sports in season, and which markets a bookmaker has (a developer's test call).

Checked by: `ThroughStewardTest`

#### Scenario: A save inside a call
- **WHEN** `GoalCalls.teams` saves its answer with `StewardEndpoints.save(...)`
- **THEN** `ThroughStewardTest` fails naming `GoalCalls.java`

### Requirement: Logs hold names only
A failure SHALL be logged by its API and status ("GOAL API 429") or by its type, never by its message, which can hold
a response body or SQL text. The message itself MAY still be shown on the page.

Checked by: `FailuresTest`

#### Scenario: A refused key
- **WHEN** GOAL API answers 401 with a body naming the key
- **THEN** the log line says "GOAL API 401" and nothing of the body
