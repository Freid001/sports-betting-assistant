# Proposal: Odds Calls From Steward

## Why

Settings' Odds API rows (match result, extra markets, bet window) are the app's own preview (`OddsBreakdowns`), not
Steward's calls lists, because the Football page decides what Refresh Odds fetches and sends it with the request
(`?bookmakers=`, `&markets=`, `&ids=` of favourites' matches, cut to What Fits on the page). So the preview and the run
can drift apart, and Steward's calls lists for the odds endpoints aren't used. The choices themselves (bookmaker,
match result on or off, Favourites or All, ticked markets) are already saved settings on the server (B28 left this for
later).

## What Changes

- **The server decides what Refresh Odds fetches**, from the saved settings and favourites: the match result for each
  competition with games, then the ticked, offered extra markets for each match in scope (favourites' or all), soonest
  kick-off first. The page sends only which choice was picked in the pop-up (All, or What Fits with how many).
- **The rows and the pop-up are Steward's calls lists of `OddsEndpoints`**, built from those same lists (written calls
  on `odds` and `eventOdds`), in the app's words (`CallNames`: "Premier League", "Arsenal v Chelsea · Sat 20 Dec",
  "Both Teams to Score"). Their counts and costs price the Refresh Odds pop-up, so the pop-up, the rows and the run
  are one list.
- **One extra-markets call per match**, as The Odds API bills it: "Arsenal v Chelsea · Both Teams to Score, Over/Under
  Goals · 2 credits" (today's rows list one line per market).
- **Bet window's row** is Steward's list of the `eventOdds` call a window makes for a followed game (the match result
  if on, the ticked markets, all goal lines), at essential priority.
- `OddsBreakdowns` shrinks to the lists of values; the page's own favourites filter and What Fits slicing go.

## Capabilities

### Modified Capabilities
- `odds`: Refresh Odds runs the server's list from the saved choices, in Steward's order.
- `app-settings`: the Odds API rows are Steward's calls lists, a call per match for extra markets.

## Impact

`controller/FootballController` (`/api/football/refresh`, `/refresh-markets`), `service/OddsCacheService`,
`service/OddsExtras`, `service/OddsBreakdowns`, `config/RefreshBreakdowns` (odds lists), `config/GoalCallNames` (or an
`OddsCallNames`), `static/js/pages/football-page.js`, `settings-page.js` and their tests, `docs/api-calls.md`, B30.

**Out of scope:** automatic fetching; GOAL API; changing what any call costs or which markets exist; competitions out
of season (no games in 30 days) stop being listed rather than shown as "not due" (they cost nothing either way).
