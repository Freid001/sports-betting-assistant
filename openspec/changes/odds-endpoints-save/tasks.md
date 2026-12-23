# Tasks

## 1. Savers for what's saved today

- [ ] 1.1 Tests (`OddsCacheServiceTest`, `OddsEndpointsTest`): after Refresh Odds, a listing, extra markets and a bet window, Steward's fetch log has each call; each save happens once
- [ ] 1.2 `OddsSavers` (`MatchOdds`, `Events`, `ExtraMarkets`, `BetWindow`) taking `ObjectFactory<OddsCacheService>`, parsing with `TheOddsApiOdds`' parsing; `@SaveWith` on the endpoints
- [ ] 1.3 Split `eventOdds` into `extraMarkets` and `betWindow` (with `point`); `OddsCalls`, `TheOddsApiOdds`, `OddsExtras`, `OddsLive`, `OddsPlan`'s calls lists follow
- [ ] 1.4 `OddsRefresh`, `OddsExtras`, `OddsLive` stop saving after the call; `support/OddsCache` registers the savers; every odds test green

## 2. The free list by Steward's rule

- [ ] 2.1 Test: listed at 10:00, a restart, 10:15 makes no call, 10:31 makes 1; forced: whatever the age
- [ ] 2.2 `events(sport, days)` with `@Stale(after = "30m")`, the window worked out in `OddsCalls`; `listMatches` uses `fetchIfDue()` (or `fetch()` when forced); `lastListed` goes; Clear Data evicts the calls

## 3. Empty and failed responses

- [ ] 3.1 Tests: 12 saved matches survive a 429 and an empty 200; neither call is logged
- [ ] 3.2 `OddsSavers.MatchOdds` throws on an empty list for a competition in season; Refresh Odds reports it for that competition

## 4. Finish

- [ ] 4.1 A source check: no Odds API path outside `OddsCalls`
- [ ] 4.2 README if anything a user sees changes; decision B40 in `docs/decisions.md`
- [ ] 4.3 `.\run test` green, JS tests green, `openspec validate --all --strict`
