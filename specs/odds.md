# Odds: Refresh Odds, bookmakers, extra markets, live odds

[← Specs](README.md) · Vendor: The Odds API (500 credits a month, free plan) · Why: B4, B5

**For:** the bookmaker's prices, fetched as cheaply as possible and kept.

| Id | Requirement | Checked by |
|---|---|---|
| OD-1 | Refresh Odds fetches the match result for every match in the configured tournaments. Tournaments without fixtures are skipped for free. | OddsCacheServiceTest |
| OD-2 | The coming matches are listed for free, without odds, and Refresh Odds fills them in. | OddsCacheServiceTest |
| OD-3 | **Bookmaker:** Sky Bet, Betway, Paddy Power or William Hill, picked in Refresh Odds and kept on the server for the whole app. Each bookmaker's prices are kept separately. With the bookmaker Off, no odds are asked for, and Refresh Odds is disabled. | OddsCacheServiceTest, football-page.test.js |
| OD-4 | **Extra markets:** a tick box per market, each with "up to N credits", and a running total. Matches: Off, ★ Favourites' matches, or All. Only ticked markets are fetched and replaced. | OddsCacheServiceTest, football-page.test.js |
| OD-5 | Markets the picked bookmaker doesn't offer are greyed out and refused (asking for one can empty the whole answer). | OddsCacheServiceTest |
| OD-6 | Extra markets use every credit left and then stop. They report failed matches, and stop on a rate limit. | OddsCacheServiceTest |
| OD-7 | A normal Refresh Odds keeps the extra markets and drops finished matches. | OddsCacheServiceTest |
| OD-8 | A failed refresh keeps the odds already saved. | OddsCacheServiceTest |
| OD-9 | The quota is read through the free sports call. Missing credit numbers count as zero. | OddsCacheServiceTest |
| OD-10 | **Live odds at bet windows:** at each saved timeline point (Framework §7 windows), the result and the bookmaker's goals markets are fetched, exactly as ticked in Settings, and kept apart by point. An empty answer keeps that point's odds. A refused fetch says why. | OddsCacheServiceTest, LiveOddsAtPointsTest |
| OD-11 | A game with no saved odds is skipped at once, without retrying. | LiveOddsAtPointsTest |
| OD-12 | An odds event is linked to its GOAL API game, and the game finds it by id. | OddsCacheServiceTest |
