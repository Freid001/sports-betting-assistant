## Purpose

Rules that keep the code easy to change: one way to run SQL, in one place.

## ADDED Requirements

### Requirement: SQL only in repositories, through JdbcClient
All SQL SHALL be in `@Repository` classes using Spring's `JdbcClient`, and no other class SHALL call `store.update`, `store.query` or `store.first`.

Checked by: `SqlPlacementTest`

#### Scenario: SQL in a service
- **WHEN** a service adds `store.query("SELECT ...")`
- **THEN** `SqlPlacementTest` fails naming the service and the line
