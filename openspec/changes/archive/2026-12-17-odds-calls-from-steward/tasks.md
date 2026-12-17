# Tasks

## 1. One list of values
- [x] 1.1 `OddsPlanTest`: competitions with games, favourites' or all matches soonest first, ticked ∩ offered markets; What Fits keeps the soonest
- [x] 1.2 `OddsPlan` from `SettingsService`, favourites and saved games; `ApiCallNames` (was GoalCallNames); `@Describe` on `odds` and `eventOdds`; Steward: written calls keep their values, `forEach(records)`, `as(Action.class)`

## 2. Rows from Steward
- [x] 2.1 Tests: the three rows are Steward's calls lists of `OddsEndpoints` (a call per match for extra markets), no calls made
- [x] 2.2 `RefreshBreakdowns`' odds beans from written calls on `OddsPlan`'s lists; `OddsBreakdowns` reduced to what's left, or removed

## 3. The server runs it
- [x] 3.1 Tests: `POST /api/football/refresh-odds` (All, and `upTo`) fetches what the rows list; a failed answer keeps saved odds
- [x] 3.2 The endpoint (`RefreshOddsController`); `/refresh` and `/refresh-markets` left as they are; the pop-up's price from the calls lists

## 4. The page
- [x] 4.1 `football-page.test.js`: Refresh Odds sends only the choice; no ids or markets in the URL
- [x] 4.2 `football-page.js`: the favourites filter and What Fits slicing go

## 5. Docs
- [x] 5.1 `docs/api-calls.md`, B30, `openapi.yaml`; `.\run test` green; archive
