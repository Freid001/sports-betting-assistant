# Feature Specification: Value Check

**Status:** As built (3 Dec 2026) · **Code:** `static/js/shared/value-check.js`, `football-data.js` (fair chances,
chance tags), `match/match-stats.js` (which games feed the model) · **Tests:** `value-check.test.js`,
`value-check-ui.test.js`, `in-play.test.js` · **Why:** B2, B6 · **Rules source:** Betting Framework Spec §2, §5.3, §8

[← Specs](README.md)

## Summary

For every priced outcome, the Value Check gives **our chance** of it happening, and a **verdict** on whether the price
is worth it. It starts from the bookmaker's own chance and lets a simple goals model move it only a little, because
bookmakers usually know more than our model. It must never turn a long shot into a big-looking edge without saying how
little data it rests on.

## User scenarios

### Story 1: is this price worth it? (P1)
On the match page I see each outcome with its odds, our chance and a verdict, so I can tell value from a likely
winner at a bad price.

**Independent test:** open a match with odds and at least 8 home games for the home side and 8 away games for the
away side, and every Match Result outcome shows Odds · Chance · Verdict.

### Story 2: what should I bet, if anything? (P1)
Best Bets lists only value outcomes (+5% or better), best first, with a suggested stake, or "No Bet". Fair Price bets
are listed apart, as optional.

### Story 3: how sure is it? (P2)
I can see how much data the estimate rests on (confidence), and the verdict is softened when that's thin.

### Story 4: the other markets (P2)
Goals lines, BTTS, first-half result, half-time/full-time, correct score and goalscorers get chances and verdicts
from the same goals model. Markets it can't price show "–".

## Acceptance scenarios

These are worked with the real formulas (the numbers are rounded).

1. **The bookmaker's fair chance.** **Given** Match Result odds of 2.0 / 3.5 / 4.0 (home / draw / away), **when** the
   margin is removed, **then** the fair chances are 48.3% / 27.6% / 24.1%, and the margin is 3.6%.
2. **A modest edge.** **Given** those odds, a model saying 60% / 22% / 18%, and Medium confidence (8–11 games),
   **when** the chances are nudged, **then** ours are **53.3%** / 25.3% / 21.5%. Home moved half-way (to 54.1%), was
   capped at +5 points (53.3%), and the other two were re-scaled so the total is 100%. Home returns +6.6% per £1 →
   **Good Value**; draw −11.6% → Poor Price; away −14.1% → Poor Price.
3. **Thin data.** **Given** the same, but Low confidence (4–7 games, cap 3 points), **then** home is 51.3%, returning
   +2.6% → **Fair Price** (no value claimed).
4. **A short favourite the model dislikes.** **Given** odds of 1.25 / 6.0 / 15.0 and a model saying 60% / 20% / 20%,
   **when** nudged at Medium confidence, **then** the favourite drops from 77.4% to 73.8% (−7.7%, Poor Price), the draw
   rises to 18.4% (+10.5%, Good Value), and the away win rises from 6.5% to **7.7%: +16.1%, Great Value**, despite
   being a Moonshot. The fifth-of-its-chance cap held (6.5% could move by at most 1.3 points), but on a long price even
   that is a big return. See open question Q2.
5. **No data.** **Given** no saved games for either side, **then** there's no model, no verdicts, and the page says
   why.
6. **Recommendations.** **Given** checked outcomes, **then** Best Bets keeps only those returning ≥ +5%, priced 1/3
   (1.33) or bigger, not correct score and not first goalscorer (Framework §8). At most 5, best verdict first, then
   higher chance, then bigger odds.
7. **Stakes.** Great Value at High or Very High confidence: £10 (see Q1). Other Great or Good Value: £5. Possible
   Value: £2. Fair Price: £2 at 35%+, else £1. Then under 20%: £1. A player market: £2 at most. Always rounded down to a
   stake-bar amount.

## Edge cases

- Fewer than 5 home games (home side) or away games (away side): use the last 10 at any venue, and multiply the home
  side's expected goals by 1.15 (the 25 Nov backtest).
- A side with no shots data, or shots covering under 80% of its goals: recent goals only.
- Expected goals never below 0.2 a side.
- Re-scaling to 100% never breaks a cap: re-scale, re-cap, and repeat until the total is 100%.
- A goalscorer with no goals yet: the bookmaker's chance and no verdict.
- Odds missing for any of the three results: no Match Result verdicts.
- Markets not priced: corners, cards, double chance, shots on target, score-or-assist show "–".

## Functional requirements

| Id | Requirement | Checked by |
|---|---|---|
| VC-1 | Fair chance = (1/odds) ÷ Σ(1/odds) across the market. Margin = Σ(1/odds) − 1. | value-check.test.js |
| VC-2 | **Goals model:** Poisson with expected goals (home) = (home side's goals scored at home + away side's goals conceded away) ÷ 2, and likewise for away. Last 10 games at the venue (see edge cases). Scores up to 10–10 summed. | value-check.test.js |
| VC-3 | When the squad's shot data covers 80%+ of a side's goals, expected scoring is half recent goals, half season shots × 0.105 goals per shot (×1.1 at home, ×0.9 away). Expected conceding takes a quarter from the keepers' shots faced. | value-check.test.js |
| VC-4 | **Our chance** = fair + ½ × (model − fair), kept within ± min(cap, 20% of fair), then re-scaled to 100% without breaking the caps. | value-check.test.js |
| VC-5 | **Confidence** from the fewer of the two sides' games used: 20+ Very High, 12+ High, 8+ Medium, 4+ Low, otherwise Very Low. **Cap:** 2 points (Very Low), 3 (Low), 5 (Medium and above). | value-check.test.js |
| VC-6 | **Return** per £1 = our chance × decimal odds − 1. The average per stake uses the Stake box (or £5). | value-check.test.js |
| VC-7 | **Verdict:** at Low or Very Low confidence, ≥ +5% is "Possible Value". Otherwise ≥ +15% Great Value, ≥ +5% Good Value, > −5% Fair Price. Then 35%+ chance, not Low or Very Low, ≥ −20% → Small Cost. Otherwise Poor Price. | value-check.test.js |
| VC-8 | **Chance tags:** 75%+ Very Likely, 50%+ Likely, 35%+ Coin Flip, 20%+ Outsider, 10%+ Long Shot, else Moonshot. | value-check.test.js |
| VC-9 | Recommendations and stakes as in acceptance scenarios 6–7. Fair Price bets (−5% to +5%, 1/3 or bigger, not avoided): at most 3, most likely first, listed apart. | value-check.test.js |
| VC-10 | Other markets use the same expected goals. The first half has 45% of each side's expected goals. Half-time/full-time has all 9 outcomes, adding to 100%. | value-check.test.js |
| VC-11 | **Goalscorer rate** = (non-penalty goals + 10 × position rate) ÷ (games + 10). Position rates: forward 0.35, midfielder 0.12, defender 0.04, goalkeeper 0.005. Scaled to the team's expected goals in this match. | value-check.test.js |
| VC-12 | The Prediction ("our view") uses expected goals fitted to the chances the verdicts use, so it agrees with the Markets. | value-check.test.js |
| VC-13 | Unpriced markets show "–". | value-check-ui.test.js |
| VC-14 | In-play: the goals still to come blend the pre-match model with live xG, and the team behind pushes. Bets fit the Framework's time window. Without live odds for the point: No Bet. | in-play.test.js |

## Key entities

- **Outcome check:** name, decimal price, fair chance, model chance, our chance, return, average for the stake,
  verdict, chance tag.
- **Model:** expected goals home and away, the home/draw/away, over 2.5 and BTTS chances, and the inputs used
  (recent games, shots used or not).
- **Confidence level:** name, minimum games, and cap.
- **Recommendation:** an outcome check plus the suggested stake and why.

## Success criteria

- **SC-1:** over logged predictions, our chances are at least as well calibrated as the bookmaker's fair chances
  (Model Accuracy → Calibration).
- **SC-2:** Recommended Bets show a positive return over time (Model Accuracy → Recommended Bets), reviewed every 20
  bets as the Framework says (§9).

## Open questions *(found while writing this spec)*

- **Q1: High and Very High confidence can never be reached.** Confidence counts the games used, but each side is
  capped at its last 10 (`match-stats.js`), so the most possible is 10 → Medium. As a result, the £10 stake (Great
  Value at High confidence) never appears. Either confidence should count more games (e.g. the whole season's), or the
  levels should be 4 / 6 / 8 / 10.
- **Q2: long shots can still show Great Value.** In scenario 4, a 15.0 shot nudged by 1.3 points reads +16%. The
  relative cap limits the chance, not the return. Options: a stricter cap under 20% chance, never "Great" below a
  chance of X, or leave it (the stake is already cut to £1 under 20%).

## Out of scope

- Corners, cards, double chance and other unpriced markets.
- Any market the Framework always avoids (it's never recommended, even when priced).
