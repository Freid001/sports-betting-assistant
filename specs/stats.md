# Stats: Refresh Matches, results, tables, squads

[← Specs](README.md) · Vendor: GOAL API (1,000 calls a day, free plan) · Why: B4, B7

**For:** results, fixtures, tables, scorers and squads, fetched only when due.

| Id | Requirement | Checked by |
|---|---|---|
| ST-1 | Refresh Matches fetches each tournament's data, and only the domestic leagues its clubs need. Other leagues are off by default. | StatsRefreshServiceTest |
| ST-2 | Teams once a season, fixtures after 6 hours, and results only when a game has finished since the last refresh. | StatsRefreshServiceTest |
| ST-3 | A competition with no games coming up costs just its teams and fixtures. Unticked parts cost nothing. | StatsRefreshServiceTest |
| ST-4 | Squads are fetched for teams playing within 2 weeks and kept for a month. Top scorers missing from their squads aren't looked up. | StatsRefreshServiceTest |
| ST-5 | The estimate in the Refresh Matches pop-up counts only what's due. After Clear Data, squads and players are estimated. | StatsRefreshServiceTest, football-page.test.js |
| ST-6 | **League tables are worked out from saved results** (level on points: goal difference, then goals scored). | StatsRefreshServiceTest |
| ST-7 | A team's results come newest first, and stay the same until new ones are saved. | StatsRefreshServiceTest |
| ST-8 | Head to head: 1 call the first time a match is opened, then kept for a week. | FootballStatsControllerTest |
| ST-9 | Refresh Matches runs on the task executor. Clicking twice doesn't start a second run. | StatsRefreshServiceTest |
| ST-10 | Damaged answers are treated as empty. | StatsRefreshServiceTest |
| ST-11 | `stats.league-scorers: false` saves a call per league. | StatsRefreshServiceTest |
| ST-12 | Team crests and flags are found and kept. | TeamLogoServiceTest |
