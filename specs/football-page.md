# Football page: the match list

[← Specs](README.md) · Page: `/football`

**For:** at a glance, which upcoming matches in my tournaments have a price worth looking at.

| Id | Requirement | Checked by |
|---|---|---|
| FB-1 | Upcoming matches in the configured tournaments (`football.tournaments`), one card per day, with club crests or national flags. | football-page.test.js |
| FB-2 | The list comes from Refresh Matches (no odds needed). Refresh Odds adds the prices. | StatsRefreshServiceTest (theFootballPagesMatchesComeFromRefreshStatsWithoutAnyOddsSaved) |
| FB-3 | Odds show as UK fractions in coloured badges (green likely, red long shot). A stake (typed, or £5 / £10 / £20 / £50) shows returns instead. | football-page.test.js |
| FB-4 | The **Pick** column shows the outcome that's reasonably likely (35%+) and at least a fair price, or "No Value". | football-page.test.js |
| FB-5 | Status is the last column: Pre-Match, LIVE with the minute and score for followed games, or FT with the saved score. A finished game has no prices. | football-page.test.js |
| FB-6 | A game GOAL API still marks live hours after it ended shows FT and its last score. | football-page.test.js |
| FB-7 | **★ Favourites:** clubs and countries picked once (grouped by league, searchable). Their matches get a ★ and can be filtered. They survive a restart. | FavouritesControllerTest, favourites-ui.test.js |
| FB-8 | **Watching** lists only the games followed live (remembered). | football-page.test.js |
| FB-9 | With nothing saved, it says "No Upcoming Matches", with a button that opens Refresh Matches without calling GOAL API. | football-page.test.js |
| FB-10 | **Guide** explains the badges, chance tags and verdicts. | football-page.test.js |
| FB-11 | When Refresh Matches finishes, the list reloads. | football-page.test.js |
