## 1. The plan (stats)

- [ ] 1.1 `service/RefreshPlan` with `PlannedCall` and `plan(Parts, fresh)`: teams, fixtures, results/table/scorers per competition with games, scorer re-reads, other leagues, squads soonest first; plain `label` and `why`; `due` from saved state
- [ ] 1.2 `StatsRefreshService.estimate()` counts `parts` (due) and `freshParts` (all) from the plan
- [ ] 1.3 `StatsRefreshService.run()` walks the plan's due calls by `kind` (History unchanged); existing `StatsRefreshServiceTest` cases pass unchanged
- [ ] 1.4 Each part's due calls run inside `steward.run(<part action>, units, null, …)`, each call at its part's priority (`Steward.at`); none without a Steward bean
- [ ] 1.5 Tests: squads soonest first with due / skipped; results up to 5 pages counting 7; estimate equals the list and a refresh makes exactly those calls (fake server); no "/competitions/" or "/teams/" in any label; a part that makes more calls than declared, 3 runs in a row, gets Steward's "Possibly … costs about" warning; a squad call runs at NORMAL and History at OPTIONAL

## 2. The endpoint

- [ ] 2.1 `model/CallBreakdown` records with `@Schema`; priority from the part's `BettingActions` action; What Fits order numbers the due calls
- [ ] 2.2 `GET /api/football/stats/breakdown?part=` on `FootballStatsController` (`@Operation`); unknown part → 400; `docs/openapi.yaml` regenerated
- [ ] 2.3 `FootballStatsControllerTest`: an answer for squads; 400 for "foo"; no API calls made

## 3. Template: clickable cost rows

- [ ] 3.1 `ui-bits.js` usage box: a cost row's third element `onClick` draws its text as a kit link; gallery example
- [ ] 3.2 Template test (`ui.test.js`) and its usage-box spec line; committed in the template repo

## 4. Settings pop-up

- [ ] 4.1 `static/js/pages/call-breakdown.js`: `UI.modal` "<Part> Refresh", priority badge, rows by competition (squads by kick-off), numbered, "due now" / "saved: skipped now"
- [ ] 4.2 `settings-page.js`: the four Refresh Matches rows pass `onClick` opening the pop-up for their part; script loaded on Settings
- [ ] 4.3 `call-breakdown.test.js` and a `settings-page.test.js` case: clicking squads opens "Squads Refresh" with 3 teams, 2 due, and no GOAL API call

## 5. Docs and specs

- [ ] 5.1 Update the "Checked by" lines in this change's spec deltas with the tests' names
- [ ] 5.2 README (Settings: click a cost for its calls), `docs/api-calls.md` (the breakdown row), `docs/decisions.md` entry (one plan for estimate, breakdown and run)
- [ ] 5.3 `.\run test` green; `openspec validate call-breakdown --strict`
