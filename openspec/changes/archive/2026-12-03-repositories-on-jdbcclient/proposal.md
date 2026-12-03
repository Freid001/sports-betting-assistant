## Why

All SQL is in `@Repository` classes, but most still use the template's older `Store` helpers (`store.update`,
`store.query`, `store.first`): about 155 calls across six repositories, plus a few in services. New code uses Spring's
`JdbcClient`. Having two ways to run SQL is confusing, and the helpers hand back hand-built rows rather than records.

## What Changes

- Each betting repository moves to `JdbcClient`, one at a time: Game, Player, Prediction, Live, Odds, Football.
- Rows become small records where a repository hands them out, so `Map<String, Object>` rows stop leaking.
- The remaining `store.*` SQL calls in services move into repositories.
- In the template: `Store.update / query / first` are marked `@Deprecated` once no app uses them, and are removed later.

Out of scope: schema changes, and the vendor model (`own-data-model-*`, which changes what some of these rows are).

## Capabilities

- **code-health**: added: SQL only through `JdbcClient` in repositories.
- No behaviour changes: each repository's existing test must pass unchanged.

## Impact

Six repository classes and their tests, a few services, and `Store` in the template. Each repository is its own commit
with `.\run test` green.
