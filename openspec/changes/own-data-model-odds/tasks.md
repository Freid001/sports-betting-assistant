## 1. Our model and the port

- [ ] 1.1 Records in `model/odds/` with `@Schema`; tests for their invariants (decimal odds > 1, ISO-8601 UTC times)
- [ ] 1.2 `OddsProvider` port; `TheOddsApiOdds` adapter converting The Odds API's answers (tests from saved answers)

## 2. Use them

- [ ] 2.1 `OddsRepository` reads and writes our records (Flyway `V2__` if a column changes)
- [ ] 2.2 `OddsCacheService` uses the port, not the client
- [ ] 2.3 `/api/football/games/{sport}` answers our records; `ApiDocsTest` and the controller tests updated
- [ ] 2.4 The page scripts read our names; all script tests green
- [ ] 2.5 `GET /api/capabilities`

## 3. Guard and finish

- [ ] 3.1 `VendorBoundaryTest`: The Odds API's field names (`bookmakers`, `outcomes`, `commence_time`...) appear only in `vendor/theoddsapi`
- [ ] 3.2 Docs: README data sources; decision entry
- [ ] 3.3 Archive; next: `own-data-model-stats`
