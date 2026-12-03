## 1. The quick ones (needs Quartermaster 0.3.0)

- [x] 1.1 Odds, football, settings, predictions, debug endpoints answer `ApiAnswer`; `meta` asOf / source / usage / warnings
- [x] 1.2 The prediction log pages (`pageIndex`, `itemsPerPage`)
- [x] 1.3 `gameId`, `homeTeamId`, `awayTeamId`; page scripts and tests updated
- [ ] 1.4 `docs/openapi.yaml` regenerated; green; commit

## 2. Stats in our own records (was own-data-model-stats)

- [x] 2.0 `/api/football/teams` (crests, GOAL API's shape for now) and `/stats/estimate` (a Map) become records
- [x] 2.1 Records in `model/stats/` (match, table row, scorer, squad player, head to head) with `@Schema`; invariant tests
- [x] 2.2 FootballRepository reads them (no column moved: no migration; saving GOAL API's answers is unchanged)
- [x] 2.3 FootballStatsController's endpoints answer them (lists in `data.items`; the names the pages read are kept, B20)
- [x] 2.4 Green; commit

## 3. Live Stats in our own records

- [x] 3.0 LiveStatsController's 14 endpoints answer `ApiAnswer` (LiveService's maps as data), typed request bodies, Problem Detail errors (B21)
- [ ] 3.1 Records for a live game, its stats, events and commentary; LiveStatsController's 14 endpoints answer them (its own change: `live-records`)
- [ ] 3.2 Page scripts read our names; `VendorBoundaryTest` covers GOAL API's names (Live Stats still reads them); green; commit

## 4. Finish

- [ ] 4.1 No `Json` left in the app; README; decision entry; archive
