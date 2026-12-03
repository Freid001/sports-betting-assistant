## Context

The model lives in the page scripts (`value-check.js`), fed by `match-stats.js` from `/api/football/data/teams/{id}/matches`. Results come from GOAL API's `/leagues/{id}/results`, newest first, 100 a page. The existing code stopped at the first game of last season.

## Decisions

- **Shin's method in the one shared function** (`fairChances`), keeping its signature: z is found by halving the range [0, 0.5) until the chances add to 1. Prices adding up to 100% or less are scaled evenly. All five callers change together, and player markets keep their own estimate.
- **Exponential time weights**, Dixon–Coles' ξ = 0.0065 a day, with games over 365 days dropped. The weighted mean defaults to weight 1, so callers without weights behave as before. The venue rule is unchanged, but counted over the year.
- **The season of a competition** is the one containing its newest saved result (1 July before it), not today's date. Out of season the table still shows the season just played, and tests don't depend on the clock.
- **History through the existing results endpoint**, read further back to last season's start (at most 15 pages), saved through `matchesJson`/`saveMatches`, marked `history/<code>/<last season start>` only when it got there. The estimate is this season's saved games plus a typical season (clubs × (clubs − 1); 189 for a 36-team cup), 100 a call, plus 1.

## Risks

- How far back GOAL API's results go is only known on the first real run. The 15-page cap bounds the cost, and the log line says what it reached.
- With little data the weighting behaves like before, so nothing is worse early in the season.
