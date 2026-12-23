# Design

## Context

`TheOddsApiOdds` (the `OddsProvider` adapter) calls The Odds API through Steward's `OddsEndpoints` proxy, parses the
`ResponseEntity<String>` into our records, and hands them back; the services save them: `OddsRefresh.save` (Refresh Odds,
in a transaction, removing not-started matches no longer listed), `OddsRefresh.saveListed` (the free list),
`OddsExtras` (extra markets), `OddsLive` (bet windows, an empty answer kept). The list's 30-minute timer is a field
(`lastListed`). `OddsPlan` builds Steward's calls lists from `OddsEndpoints` (`odds`, `eventOdds`). Tests wire it all in
`support/OddsCache`.

## Goals / Non-Goals

**Goals:** Steward saves and logs every Odds API response; one endpoint per kind of save; the free list's timer in
Steward's fetch log.

**Non-Goals:** skipping fresh paid prices; changing what's spent; the sports list's timing; Steward changes.

## Decisions

### 1. Savers call the part that saves today

Each saver (`OddsSavers.MatchOdds`, `.Events`, `.ExtraMarkets`, `.BetWindow`, in `vendor/theoddsapi`) parses the response
with `TheOddsApiOdds`' own parsing (the vendor's field names stay in the vendor folder) and calls the service's save
(`OddsRefresh.save`, `saveListed`, the extras' and the window's), looked up through `ObjectFactory<OddsCacheService>` when
a response arrives, as `GoalSavers.Live` does (no bean cycle: the service needs the endpoints). With one keeper per
endpoint (decision 2), the save itself runs inside Steward's save step: a failure logs nothing and the call stays due.
The services stop saving after the call; `TheOddsApiOdds` still returns the parsed records (cost, counts) to its caller.

Alternative considered: hand the response back for the caller to save (Live Stats' `LiveCalls`). Rejected here: each
odds endpoint has one keeper, so the save can be Steward's own.

### 2. Extra markets and bet windows: two endpoints, one path

`extraMarkets(sport, event, markets, bookmaker)` and `betWindow(sport, event, markets, bookmaker, point)`, both
`/sports/{sport}/events/{event}/odds`; `point` isn't sent, it keys the call (`HT`) and tells the saver where to put the
prices. `OddsPlan`'s calls lists use them by name. `eventOdds` goes.

### 3. The free list: `upcoming(sport, days)` with `@Stale(after = "30m")`, beside `events(sport, from, to)`

The free events path is used two ways: the next N days' matches (saved replacing unpriced ones no longer listed, at most
every 30 minutes) and a 4-hour window around one game's kick-off (to find a followed game's event; saved without
removing anything). So two endpoints on the one path: `upcoming(sport, days)` (the window worked out in `OddsCalls`, so
the key is the sport and days; Steward's rule replaces `lastListed`) and `events(sport, from, to)` (no rule). Listing
asks Steward which sports are due (`upcomingDue`) unless forced. Clear Data already empties Steward's fetch log.

### 4. Empty match odds keep what's saved

`OddsRefresh.save` removes a not-started match no longer listed only when the response lists some matches: an empty one
(a glitch, or a competition with nothing coming up) is saved as a refresh with no matches and removes nothing. A refusal
never reaches a saver's save: each saver checks the status first and throws The Odds API's refusal, so nothing is logged.

## Risks / Trade-offs

- **Two saves by mistake:** a service still saving after the call would save twice; tests assert each save happens once.
- **Tests' direct client** (`new TheOddsApiOdds(client)`, "calls made straight") saves nothing now: those tests go through
  `OddsCache` with the savers registered.
- **Fetch log rows:** one per call key (sport and days; a match's extra markets; a match's window); small.
