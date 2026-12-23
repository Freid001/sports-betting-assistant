# Tasks

## 1. Savers for what's saved today

- [x] 1.1 Tests (`OddsCacheServiceTest`, `OddsEndpointsTest`): after Refresh Odds, a listing, extra markets and a bet window, Steward's fetch log has each call; each save happens once
- [x] 1.2 `OddsSavers` (`MatchOdds`, `Events`, `ExtraMarkets`, `BetWindow`) taking `ObjectFactory<OddsCacheService>`, parsing with `TheOddsApiOdds`' parsing; `@SaveWith` on the endpoints
- [x] 1.3 Split `eventOdds` into `extraMarkets` and `betWindow` (with `point`); `OddsCalls`, `TheOddsApiOdds`, `OddsExtras`, `OddsLive`, `OddsPlan`'s calls lists follow
- [x] 1.4 `OddsRefresh`, `OddsExtras`, `OddsLive` stop saving after the call; `support/OddsCache` registers the savers; every odds test green

## 2. The free list by Steward's rule

- [x] 2.1 Test: listed at 10:00, a restart, 10:15 makes no call, 10:31 makes 1; forced: whatever the age
- [x] 2.2 `upcoming(sport, days)` with `@Stale(after = "30m")` beside `events(sport, from, to)` (a game's kick-off window), the window worked out in `OddsCalls`; listing asks Steward which sports are due unless forced; `lastListed` goes (Clear Data already empties the fetch log)

## 3. Empty and failed responses

- [x] 3.1 Tests: 12 saved matches survive a 429 (not logged) and an empty 200
- [x] 3.2 `OddsRefresh.save` removes not-started matches only when the response lists some; savers throw The Odds API's refusal before saving

## 4. Finish

- [x] 4.1 A source check: no Odds API path outside `OddsCalls`
- [x] 4.2 README if anything a user sees changes; decision B40 in `docs/decisions.md`
- [x] 4.3 `.\run test` green, JS tests green, `openspec validate --all --strict`
