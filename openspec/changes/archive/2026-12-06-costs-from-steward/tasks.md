# Tasks

## 1. Odds API's count

- [x] 1.1 Test (`OddsApiAllowanceTest`): an answer with `x-requests-used: 19` and `x-requests-remaining: 481` gives 19 used, 481 left; an out-of-credits answer (0 left in its headers) stops every call; a bad key's 401 (no headers) blocks nothing
- [x] 1.2 `OddsApiAllowance.headers()` adds `withUsed("x-requests-used")` (no 401 rule: the API doesn't say which status is which)

## 2. Squads only after a game

- [x] 2.1 Tests (`StatsRefreshServiceTest`): squad saved 30 Nov, last game 29 Nov: not due on 5 Dec; played 5 Dec: due; no squad saved: due; next game in 20 days: not due
- [x] 2.2 `squadsDue()` uses "a FINISHED game since its squad was saved" instead of `SQUAD_KEEP`; drop `SQUAD_KEEP`

## 3. The actions and the cost answer

- [x] 3.0 Needs the template's `steward-offers` change built and installed first
- [x] 3.1 Tests (`BettingActionsTest`): each piece of work is an `Action` bean with its exact cost and priority (History optional, bet windows essential); the template's offer answer knows each by name
- [x] 3.2 `config/BettingActions`: action beans for Refresh Matches' parts, Refresh Odds, Refresh Markets, Post-Match feeds, Look for Highlights, bet-window odds
- [x] 3.3 An endpoint (or the pop-up's existing one) that hands the units only the app knows (squads due, competitions due, ticked markets) to the page

## 4. Refresh Matches as a plan

- [x] 4.1 Tests: 6 + 6 + 75 with 60 left above the spare: What Fits is Fixtures, Results and the 48 squads with the soonest games; All isn't offered; History is optional (Important Only leaves it out); running the chosen choice spends what it said
- [x] 4.2 `StatsRefreshService` hands its counts to a `Plan`; its own cost sums go; the run follows the chosen items
- [x] 4.3 `football-page.js` Refresh Matches pop-up reads the cost answer (boxes, total, choices); `football-page.test.js` updated

## 5. The other pop-ups and the badges

- [x] 5.1 Tests: Refresh Odds, Refresh Markets, Post-Match, Look for Highlights pop-ups show the cost answer's numbers; a failed cost answer says so and keeps OK off
- [x] 5.2 `football-page.js` (Refresh Odds and Markets), `live-post-match.js`, `match-media.js` read the cost answer; their own sums go
- [x] 5.3 Tests: every spending button has `data-action` (and `data-units`), so the kit's badge shows Steward's number ("1 call", "~72 calls")
- [x] 5.4 Drop `api-costs.js` and the app's Show API Costs setting (the template's has the same key)

## 5b. Settings' API boxes

- [x] 5b.1 Tests (`settings-page.test.js`): each line of GOAL API's and The Odds API's usage box (teams, squads, fixtures, results, a live refresh and a match, bet windows, Refresh Odds) is the offer answer's line for that work, and the Low / Medium / High badge goes by Steward's numbers
- [x] 5b.2 `settings-page.js` reads the offers instead of `/stats/estimate` and its own text; its own sums go

## 6. ▶ follow

- [x] 6.1 Tests (`LiveServiceTest`): "about 72 calls · 11 more today" and the refusal text are Steward's numbers; learnt refreshes of 4 calls give a match of 96 (not 4)
- [x] 6.2 `LiveCosts`: Steward's likely refresh × a match's refreshes (`room(...)` prices a learnt match as one refresh); `matchCost` keeps its shape

## 7. Docs and check

- [x] 7.1 `docs/api-calls.md`: where each number comes from; a decision replacing B24's "keep their own sums"
- [x] 7.2 `openspec validate --all --strict`; `.\run test` green from `C:\Users\firei\Projects`
