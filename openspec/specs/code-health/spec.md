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
Every `/api` URL SHALL answer Quartermaster's format, `{"data": ..., "meta": ...}` (`ApiAnswer`, its D21) in camelCase, with a list in `data.items`, except the Stats and Live Stats ones listed in the test as still to move, and that list SHALL only shrink.

Checked by: `ApiDocsTest`

#### Scenario: Hand-built JSON
- **WHEN** a new endpoint answers `ResponseEntity<String>` or a `List`
- **THEN** `ApiDocsTest` fails naming it

#### Scenario: One moved
- **WHEN** `LiveStatsController.state` answers `ApiAnswer<LiveState>`
- **THEN** the test fails until it's taken off the still-to-move list

### Requirement: SQL only in repositories, through JdbcClient
All SQL SHALL be in `@Repository` classes using Spring's `JdbcClient`, and no other class SHALL call `store.update`, `store.query` or `store.first`.

Checked by: `SqlPlacementTest`

#### Scenario: SQL in a service
- **WHEN** a service adds `store.query("SELECT ...")`
- **THEN** `SqlPlacementTest` fails naming the service and the line
