## 1. One repository at a time (each: move, `.\run test` green, commit)

How: `db.sql(...)` on a `JdbcClient` over `store.dataSource()` (so it joins `store.transaction` and follows a moved file); `Sql.values` stores values as `Store` did (true/false as 1/0, times as ISO text); `Sql.first` keeps "the first row, a null row counts as none". Constructors unchanged, so the tests are too. No row reader runs a nested query (checked), so one connection is enough outside the proxy.

- [x] 1.1 `PredictionRepository` (15 calls)
- [x] 1.2 `GameRepository` (14)
- [x] 1.3 `PlayerRepository` (16)
- [x] 1.4 `LiveRepository` (23)
- [x] 1.5 `OddsRepository` (36)
- [ ] 1.6 `FootballRepository` (51); its rows as records where it hands them out
- [ ] 1.7 The `store.*` SQL left in services (`GoalMedia`, `LiveService`, `OddsCacheService`) into repositories

## 2. Guard and template

- [ ] 2.1 `SqlPlacementTest`: no `store.update/query/first` outside `repository/`, and none in new code
- [ ] 2.2 Template: `Store.update / query / first` marked `@Deprecated` (template change, released first)
- [ ] 2.3 Archive
