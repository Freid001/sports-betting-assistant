# Match page

[← Specs](README.md) · Page: `/football/match/{id}`

**For:** everything needed to decide on one match: the best bets, every market, form and, during the game, live stats.

| Id | Requirement | Checked by |
|---|---|---|
| MP-1 | **Best Bets:** the value outcomes from every market, best first, or "No Bet". Optional small bets (fair price, 35%+ chance) are listed apart. Also shows expected goals, confidence and the bookmaker's margin. | value-check.test.js |
| MP-2 | **Markets:** every priced market for the picked bookmaker, each outcome once with Odds · Chance · Verdict, sorted by verdict, then chance, then the bigger odds. | match-page.test.js |
| MP-3 | Related markets share a table with a Type column (Result: FT / HT / HT & FT; Goalscorer: First / Anytime, with team and position). Long markets show the top 5, with Show All in a pop-up. | match-page.test.js |
| MP-4 | Without odds: before any Refresh Odds it says how to get them; after one with none for this match, "No odds found". | match-page.test.js |
| MP-5 | Form and league position, a goals profile (better side of each row in bold), head to head and key players. | match-page.test.js |
| MP-6 | With little history it says so. With enough (8 home games for the home side, 8 away for the away side), there's no note. | match-page.test.js |
| MP-7 | A finished game shows its saved score and FT in the header without being followed. A game not yet played shows no score. An unknown id says not found. | match-page.test.js |
| MP-8 | **Prediction:** our call for the match, settled at full time line by line (result, scorers, cards, fouls), each green ✓ or red ✗. | match-page.test.js |
| MP-9 | **Live Match** card for followed games: Stats, Commentary and TV & Radio tabs, moving together. ■ stops refreshing at once. | match-page.test.js |
| MP-10 | **Players › Line-ups:** "not out yet" until announced, then each side's starters, subs and missing players. | match-page.test.js, LiveServiceTest |
| MP-11 | Built from the template's kit (cards, Top Players and so on), not by hand. | match-page.test.js |
