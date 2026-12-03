## 1. Our model and the port

- [x] 1.1 Records in `model/odds/` with `@Schema`; tests for their invariants (decimal odds > 1, ISO-8601 UTC times)
- [x] 1.2 `OddsProvider` port; `TheOddsApiOdds` adapter converting The Odds API's answers (tests from saved answers)

## 2. Use them

- [x] 2.1 `OddsRepository` reads and writes our records (Flyway `V2__` if a column changes)
- [x] 2.2 `OddsCacheService` uses the port, not the client
- [x] 2.3 `/api/football/games/{sport}` answers our records; `ApiDocsTest` and the controller tests updated
- [x] 2.4 The page scripts read our names; all script tests green
- [x] 2.5 `GET /api/capabilities`

## 3. Guard and finish

- [x] 3.1 `VendorBoundaryTest`: The Odds API's field names (`bookmakers`, `outcomes`, `commence_time`...) appear only in `vendor/theoddsapi`
- [x] 3.2 Docs: README data sources; decision entry
- [x] 3.3 Archive; next: `own-data-model-stats`
