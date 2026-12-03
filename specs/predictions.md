# Predictions, Bets page and Model Accuracy

[← Specs](README.md) · Page: `/bets` · Why: B2, B6

**For:** keeping the app honest: log what it predicted, settle it from the result, and compare it with the
bookmaker.

| Id | Requirement | Checked by |
|---|---|---|
| PR-1 | A prediction is saved per match and point (pre-match, then each bet window). It needs a match, a point and a kick-off. A game whose teams aren't known isn't kept. | PredictionRepositoryTest |
| PR-2 | The pre-match prediction can be updated until kick-off. Bet windows are kept as first sent. | PredictionRepositoryTest |
| PR-3 | A prediction comes back exactly as sent. Its result comes from its game once the game has finished. | PredictionRepositoryTest |
| PR-4 | Logged bets settle from the score. The report scores our chances against the bookmaker's. | value-check.test.js |
| PR-5 | **Bets page:** a card per day with that day's bets, filtered by competition and ★ Favourites, or "No Bets". | bets-page.test.js |
| PR-6 | **Model Accuracy:** a Card Table with Match Result, Calibration and Recommended Bets tabs, the model version in the footer, and "nothing logged" when empty. | bets-page.test.js |

## Not yet

- Logging placed bets with stakes and balances (Framework §9), and the 20-bet review.
- Good-bet alerts: the bookmaker's price v a sharp price (Betfair Exchange / Pinnacle), from the ideas backlog.
