# Value check: chances, verdicts, recommended bets

[← Specs](README.md) · How: README "How the value check works" · Why: B2, B6

**For:** an honest estimate of each outcome's chance, and whether the price is worth it. It must never make a long
shot look like big value.

| Id | Requirement | Checked by |
|---|---|---|
| VC-1 | The bookmaker's fair chance is its odds with the margin removed. | value-check.test.js |
| VC-2 | **Goals model:** Poisson, from the home side's recent home games and the away side's recent away games. With fewer than 5, recent games at any venue, with home advantage added back. | value-check.test.js |
| VC-3 | Evenly matched teams are equally likely to win, and a stronger home side is favourite. No saved games means no model. | value-check.test.js |
| VC-4 | **Our chance** is the fair chance moved half-way towards the model, but never by more than 5 points (2–3 with little data) or a fifth of the bookmaker's own chance. | value-check.test.js |
| VC-5 | **Verdicts**, by average return per £1 at our chance: Great Value +15% or more; Good Value +5% to +15% ("Possible Value" with thin data); Fair Price within ±5%; Small Cost for likely outcomes slightly short; otherwise Poor Price. | value-check.test.js |
| VC-6 | **Chance tags:** Very Likely 75%+, Likely 50–74%, then Toss Up, Outsider, Long Shot, Moonshot. | value-check.test.js |
| VC-7 | Confidence follows the number of games behind the model. | value-check.test.js |
| VC-8 | Other markets use the same goals model: goals lines, BTTS, first-half result (about 45% of goals before half-time), half-time/full-time (all 9, adding to 100%) and correct score. | value-check.test.js |
| VC-9 | **Goalscorers:** goals per game scaled to the team's expected goals, blended with a rate for the position (forward 0.35, midfielder 0.12, defender 0.04) worth 10 games. Players who haven't scored get the bookmaker's chance and no verdict. | value-check.test.js |
| VC-10 | **Recommended bets:** value only (+5% or better), at 1/3 or bigger, never in an avoided market (Framework §8). Fair Price bets are listed apart. | value-check.test.js |
| VC-11 | Team shots are used only when nearly every regular has them recorded. | value-check.test.js |
| VC-12 | "Our view" (the Prediction) agrees with the Markets: expected goals are fitted to the chances the verdicts use. | value-check.test.js |
| VC-13 | Not priced yet (shown as "–"): corners, cards, double chance, shots on target, score-or-assist. | value-check-ui.test.js |

## In-play

| Id | Requirement | Checked by |
|---|---|---|
| VC-14 | The goals still to come blend the pre-match model with live xG, and the team behind pushes. | in-play.test.js |
| VC-15 | In-play bets must fit the Framework's time window. Each market's chances add up to 100%. | in-play.test.js |
| VC-16 | With live odds for the point: the price and the same verdicts as the markets. Without them: No Bet (pre-match prices aren't used). | in-play.test.js |
