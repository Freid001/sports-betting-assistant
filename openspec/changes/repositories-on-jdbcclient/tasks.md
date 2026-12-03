## 1. One repository at a time (each: move, `.\run test` green, commit)

- [ ] 1.1 `PredictionRepository` (15 calls)
- [ ] 1.2 `GameRepository` (14)
- [ ] 1.3 `PlayerRepository` (16)
- [ ] 1.4 `LiveRepository` (23)
- [ ] 1.5 `OddsRepository` (36)
- [ ] 1.6 `FootballRepository` (51); its rows as records where it hands them out
- [ ] 1.7 The `store.*` SQL left in services (`GoalMedia`, `LiveService`, `OddsCacheService`) into repositories

## 2. Guard and template

- [ ] 2.1 `SqlPlacementTest`: no `store.update/query/first` outside `repository/`, and none in new code
- [ ] 2.2 Template: `Store.update / query / first` marked `@Deprecated` (template change, released first)
- [ ] 2.3 Archive
