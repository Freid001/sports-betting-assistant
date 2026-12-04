## Why

Writing the value check's spec in full turned up three problems:
- **Confidence can never pass Medium.** The model gets at most 10 games a side, but High needs 12 and Very High 20, so the £10 stake can't appear.
- **Long shots look too good.** The margin is taken off every outcome evenly, but bookmakers load more of it onto long shots. A 15.0 shot then starts too high, and a 1.3-point nudge reads as Great Value (+16%).
- **Too little history, and some of it thrown away.** On 3 Dec the median team had 5 finished games saved, none had 10 home games, Premier League matchdays 1–5 were missing, and last season wasn't saved.

## What Changes

- Fair chances by **Shin's method** everywhere a margin is removed from a full set of outcomes.
- The goals model uses **every finished game in the year before kick-off**, each weighted by e^(−0.0065 × days) (half-life about 107 days). Confidence counts them, so High and Very High become reachable. The Goals profile still shows the last 10.
- **Model version 2026-12-03.**
- **History** in Refresh Matches: last season's results and any missing games, per league, with the calls shown first, off unless ticked, stopped before it eats into the live reserve.
- League tables, a competition's results and its teams list become **this season's only**. A team's results come from the last 120 games (was 30).

Out of scope: adjusting for promoted or relegated teams' division; tuning the half-life (that waits for 100+ logged games); player markets' own margin estimate (unchanged).

## Capabilities

- **value-check**: modified (Fair chance, Goals model, Confidence).
- **stats**: modified (Tables from saved results), added (History).

## Impact

`football-data.js` (`fairChances`), `value-check.js` (weighted mean, version), `match-stats.js` (`modelViews`), `bets-page.js`, `FootballRepository`, `GoalStats.saveHistory`, `StatsRefreshService` (History part), the stats controller, and the Refresh Matches pop-up. Rule changes take effect the next day (Betting Framework). Decision B12 is added when it's archived.
