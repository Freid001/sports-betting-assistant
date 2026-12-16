## 1. The app's actions

- [x] 1.1 `GameEndsTest`: a game that kicked off 3 hours ago publishes `GameFinished("PL", game, [home, away])` once; one 1 hour ago doesn't; one of the last 3 days without a result publishes again each time; 1 July publishes `NewSeason` once
- [x] 1.2 `GameFinished`, `NewSeason`, `GameEnds` (its last check in settings), run before each refresh and estimate

## 2. Fixtures and teams

- [x] 2.1 Test: Steward's planned teams and fixtures calls equal `RefreshPlan`'s for the same saved data; an empty answer keeps saved fixtures
- [x] 2.2 `GoalEndpoints` and `GoalCalls` with `teams` and `fixtures`; `GoalStats` split into fetch and save; the refresh's first stage from Steward's plan; `teamsDue`, `fixturesDue` removed

## 3. Results, table, scorers and squads

- [x] 3.1 Tests as 2.1 for each, and for a finished game making only its league and its two teams due
- [x] 3.2 Move them onto endpoints (`@Pages` for results, the scorers re-read as a `StalenessPolicy`, `RefreshLists`); `resultsDue` and the old squads rule removed (`RefreshPlan` goes with the pop-ups, 4.1)

## 4. The pop-ups read the same

- [ ] 4.0 For each row (teams, fixtures, results, squads, the three odds rows): a test that the breakdown pop-up's groups and lines match today's, through `@Describe` and `CallNames`; decide squads' grouping (design 6)
- [ ] 4.1 `RefreshPlan` and `RefreshBreakdowns` removed; Settings' rows open Steward's calls lists

## 5. Odds

- [ ] 5.1 Tests: match result, extra markets, bet windows as endpoints plan the same calls as today
- [ ] 5.2 The Odds API endpoints in `vendor/theoddsapi`; `OddsBreakdowns` removed

## 6. Wrap-up

- [x] 6.0 Carry the app's own "last refreshed" times into Steward's fetch log once, so the first refresh after the move doesn't fetch everything again (needs a small Steward addition: marking a call fetched at a time)

- [ ] 6.1 README if what the user sees changed; a decision in `docs/decisions.md`; `openspec validate --all --strict`; `.\run test` green
