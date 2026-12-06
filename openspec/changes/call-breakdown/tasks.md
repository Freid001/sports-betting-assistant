## 1. The plan (stats)

- [ ] 1.1 `service/RefreshPlan` with `PlannedCall` and `plan(Parts, fresh)`: teams, fixtures, results/table/scorers per competition with games, scorer re-reads, other leagues, squads soonest first; plain `label` and `why`; `due` from saved state
- [ ] 1.2 `StatsRefreshService.estimate()` counts `parts` (due) and `freshParts` (all) from the plan
- [ ] 1.3 `StatsRefreshService.run()` walks the plan's due calls by `kind` (History unchanged); existing `StatsRefreshServiceTest` cases pass unchanged
- [ ] 1.4 Each part's due calls run inside `steward.run(<part action>, units, null, …)`, each call at its part's priority (`Steward.at`); none without a Steward bean
- [ ] 1.5 Tests: squads soonest first with due / skipped; results up to 5 pages counting 7; estimate equals the list and a refresh makes exactly those calls (fake server); no "/competitions/" or "/teams/" in any label; a part that makes more calls than declared, 3 runs in a row, gets Steward's "Possibly … costs about" warning; a squad call runs at NORMAL and History at OPTIONAL

## 2. Breakdowns (needs the template's action-breakdowns)

- [ ] 2.1 `config/RefreshBreakdowns`: an `ActionBreakdown` bean for teams, fixtures, results and squads from the plan (fresh, due marked), groups by competition (squads by kick-off day)
- [ ] 2.2 Test: `/api/allowances/breakdown?action=squads` answers Peterborough, Brentford, Oxford with 2 due, priority NORMAL, and no API call
- [ ] 2.3 `settings-page.js`: the four Refresh Matches rows name their action; `settings-page.test.js` checks the links are there

## 3. Docs and specs

- [ ] 3.1 Update the "Checked by" lines in this change's spec deltas with the tests' names
- [ ] 3.2 README (Settings: click a cost for its calls), `docs/api-calls.md` (the breakdown row), `docs/decisions.md` entry (one plan for estimate, breakdown and run)
- [ ] 3.3 `.\run test` green; `openspec validate call-breakdown --strict`
