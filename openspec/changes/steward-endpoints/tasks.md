## 1. Fixtures

- [ ] 1.1 Test: Steward's planned fixture calls equal `RefreshPlan`'s for the same saved data; empty answer keeps saved fixtures
- [ ] 1.2 `ScoresApi.fixtures` with `@ForEach` and `@SaveWith` into the fixtures table; the refresh and settings page from Steward's plan; the app's fixture due checks removed

## 2. Squads and results

- [ ] 2.1 Tests as 1.1 for squads (`atMost`, `after`, `@StepByStep`) and results (`@Pages`)
- [ ] 2.2 Move both onto endpoints

## 3. Odds

- [ ] 3.1 Tests: match result, extra markets (`@With`, `@Cost` from markets × regions), bet windows (essential); credits from Steward's balance
- [ ] 3.2 The Odds API interface in `vendor/theoddsapi`; `OddsCredits` replaced by `steward.balance("odds-api")`

## 4. Live and clean-up

- [ ] 4.1 Test: following a game asks Steward to confirm a whole match (live's "A whole match fits" scenarios still pass)
- [ ] 4.2 `LiveCosts` replaced by a plan's confirmation
- [ ] 4.3 Remove `RefreshPlan`, `RefreshBreakdowns`, `OddsBreakdowns`, `OddsCredits`, `LiveCosts` and their tests; fix the "Checked by:" lines naming them (app-settings, odds)
- [ ] 4.4 README if what the user sees changed; a decision in `docs/decisions.md`; `openspec validate --all --strict`; `.\run test` green
