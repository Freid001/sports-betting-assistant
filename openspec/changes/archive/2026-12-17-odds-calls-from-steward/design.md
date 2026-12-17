# Design

## Context

`football-page.js` builds Refresh Odds' plan itself: `/api/football/refresh?bookmakers=` (match result), then
`/refresh-markets?bookmaker=&markets=&ids=`, the ids being favourites' matches in 30 days, sliced to `maxMatches` when
the person picks What Fits. `OddsBreakdowns` re-derives the same lists from `SettingsService.refreshOptions()`,
favourites and `FootballRepository.upcomingGames(30)` for the Settings rows. Odds calls already go through
`OddsEndpoints` (Steward runs and prices each).

## Goals / Non-Goals

**Goals:** one list per row, used for the rows, the pop-up's price and the run; the server decides; Steward's calls
lists, not the app's preview.

**Non-Goals:** automatic fetching; new markets; GOAL API.

## Decisions

- **One source of values.** A small `OddsPlan` service gives, from settings and what's saved: the competitions to price
  (with games in 30 days), the matches in scope for extra markets (soonest first) and the markets to ask (ticked ∩
  offered). Refresh Odds runs from it; the calls lists are built from it. Alternative: `@ForEach` rules on
  `OddsEndpoints`: rejected for now, because `eventOdds` serves both extra markets and bet windows with different
  values, and written calls (`endpoints.calls(OddsEndpoints.class, api -> api.eventOdds(...))`) give each list its own.
- **The page sends the choice, not the list.** `POST /api/football/refresh-odds?matchResult=&upTo=N` (N: What Fits'
  count of extra-markets calls; absent: All). The old `/refresh` and `/refresh-markets` stay as they are for now.
- **Names.** `ApiCallNames` (was `GoalCallNames`: Steward takes one `CallNames`) names competitions, matches and
  markets too; `@Describe` on `odds` and `eventOdds` gives what and why.
- **Steward additions.** Written calls keep the values written, `forEach(records)` fills by name, and `as(Odds.class)`
  lists an endpoint's calls under an action's name and priority, each at its own cost.
- **Order and What Fits.** Calls are listed soonest kick-off first; Steward numbers the due ones and What Fits cuts
  from the end, so `upTo` keeps the soonest.

## Risks / Trade-offs

- The rows change shape (a call per match, not per market): closer to the bill, but a visible change; spec updated.
- An `Endpoints` written-calls list per row is rebuilt on each open: cheap (no calls), reads saved games only.
