## Context

`OddsRefresh`, `OddsExtras` and `OddsLive` call `OddsProvider` (our port); `TheOddsApiOdds` implements it with
`OddsApiClient.get(path, params)` and turns The Odds API's JSON into our `Match` records. Steward guards the client
(credits from headers). `OddsBreakdowns` builds the Settings rows from settings and saved games.

## Decisions

1. **Endpoints below the adapter.** `OddsEndpoints` is The Odds API's calls as they are (paths and parameters in
   `vendor/theoddsapi`, returning the raw response); `TheOddsApiOdds` keeps converting into our model. The port and
   services stay as they are, so the "our own data model" plan is unaffected.
2. **Methods:** `sports()`, `events(sport, days)`, `odds(sport, markets, bookmakers, days)`,
   `eventOdds(sport, event, markets, bookmaker)`, `markets(sport, event, regions)`. Lists as comma-separated strings, so
   a call's key reads plainly ("OddsEndpoints.odds(soccer_epl, h2h,totals, skybet, 30)").
3. **Costs:** `@Cost("#markets.split(',').length")` on the priced calls, `@Cost("0")` on sports and events, `@Cost("1")`
   on markets; Steward still learns the real cost from `x-requests-last`.
4. **Priorities as now:** bet windows run inside `Steward.at(ESSENTIAL)`; the endpoints take the caller's priority.
5. **Lists:** `OddsLists` gives the competitions with odds (in season), favourites' games in 30 days and the ticked
   markets; Refresh Odds' rows are `odds` over the competitions, Refresh Markets' are `eventOdds` over favourites'
   games, each `@Describe`d as today ("Premier League · match result", "a favourite team's match").

## Risks / Trade-offs

- These paths spend the month's 500 credits: each step's tests check the same calls and credits as today
  (`OddsCacheServiceTest`, `LiveOddsAtPointsTest`) before the old code goes.
