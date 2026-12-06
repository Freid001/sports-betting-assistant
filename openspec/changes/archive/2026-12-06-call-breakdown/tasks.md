## 1. The plan (stats)

- [x] 1.1 `service/RefreshPlan` with `PlannedCall` and `plan(Parts, fresh)`: teams, fixtures, results/table/scorers per competition with games, scorer re-reads, other leagues, squads soonest first; plain `label` and `why`; `due` from saved state
- [x] 1.2 `StatsRefreshService.estimate()` counts `parts` (due) and `freshParts` (all) from the plan
- [x] 1.3 `StatsRefreshService.run()` walks the plan's due calls by `kind` (History unchanged); existing `StatsRefreshServiceTest` cases pass unchanged
- [x] 1.4 Each part's due calls run inside `steward.run(<part action>, units, null, …)`, each call at its part's priority (`Steward.at`); none without a Steward bean
- [x] 1.5 Tests: squads soonest first with due / skipped; results up to 5 pages counting 7; estimate equals the list and a refresh makes exactly those calls (fake server); no "/competitions/" or "/teams/" in any label; each part recorded as its Steward run; (the warning itself: Steward's own tests)

## 2. Breakdowns (needs the template's action-breakdowns)

- [x] 2.1 `config/RefreshBreakdowns`: an `ActionBreakdown` bean for teams, fixtures, results and squads from the plan (fresh, due marked), groups by competition (squads by kick-off day)
- [x] 2.2 Test: `/api/allowances/breakdown?action=squads` answers Peterborough, Brentford, Oxford with 2 due, priority NORMAL, and no API call
- [x] 2.3 `settings-page.js`: the four Refresh Matches rows name their action; `settings-page.test.js` checks the links are there

## 3. Docs and specs

- [x] 3.1 Update the "Checked by" lines in this change's spec deltas with the tests' names
- [x] 3.2 README (Settings: click a cost for its calls), `docs/api-calls.md` (the breakdown row), `docs/decisions.md` entry (one plan for estimate, breakdown and run)
- [x] 3.3 `.\run test` green; `openspec validate call-breakdown --strict`

## 4. Steward 0.4 and the Odds API

- [x] 4.1 The four breakdowns are Steward `Breakdown` beans with a reason for a call that isn't due; results listed page by page
- [x] 4.2 `OddsBreakdowns`: match result (2 per competition, out of season not due), extra markets (favourites' matches × ticked markets the bookmaker offers), bet window (essential); `OddsBreakdownsTest`
- [x] 4.3 Settings' Odds API rows name their actions; `settings-page.test.js`

