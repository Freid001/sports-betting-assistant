## 1. Fixtures

- [ ] 1.1 Test: Steward's planned fixture calls equal `RefreshPlan`'s for the same saved data; empty answer keeps saved fixtures
- [ ] 1.2 `ScoresApi.fixtures` with `@ForEach` and `@SaveWith` into the fixtures table; the refresh and settings page from Steward's plan; the app's fixture due checks removed

## 2. Squads and results

- [ ] 2.1 Tests as 1.1 for squads (`atMost`, `after`, `@StepByStep`) and results (`@Pages`)
- [ ] 2.2 Move both onto endpoints

## 3. Odds

- [ ] 3.1 Tests: match result, extra markets (`@With`, `@Cost` from markets × regions), bet windows (essential); credits from Steward's balance
- [ ] 3.2 The Odds API interface in `vendor/theoddsapi`; `OddsCredits` replaced by `steward.balance("odds-api")`

## 4. The pop-ups read the same

- [ ] 4.0 For each part (fixtures, squads, results, the three odds rows): a test that the breakdown pop-up's groups (competition, kick-off day) and lines (what each call is for, why it isn't due) match today's. Where they differ, fix Steward's wording if it's generic, or give the app's own labels through the annotations; never a hand-written list

## 5. Live and clean-up

- [ ] 5.1 Test: following a game asks Steward to confirm a whole match (live's "A whole match fits" scenarios still pass)
- [ ] 5.2 `LiveCosts` replaced by a plan's confirmation
- [ ] 5.3 Remove `RefreshPlan`, `RefreshBreakdowns`, `OddsBreakdowns`, `OddsCredits`, `LiveCosts` and their tests; fix the "Checked by:" lines naming them (app-settings, odds)
- [ ] 5.4 README if what the user sees changed; a decision in `docs/decisions.md`; `openspec validate --all --strict`; `.\run test` green
