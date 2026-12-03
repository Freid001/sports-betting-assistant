# Live: following games, stats, commentary, line-ups, alerts

[← Specs](README.md) · Vendors: GOAL API, the BBC (scraped) · Why: B4, B8

**For:** following today's games with live stats, without wasting calls.

## Following and refreshing

| Id | Requirement | Checked by |
|---|---|---|
| LV-1 | Today's games are ticked to follow, up to `goal-api.max-games`. Ticks survive a restart. Unknown games are ignored. | LiveServiceTest |
| LV-2 | Ticking a 3pm game at 7am costs nothing until kick-off. | LiveServiceTest |
| LV-3 | The games list is reused for 3 hours. | LiveServiceTest |
| LV-4 | A live game is refreshed every `goal-api.refresh-minutes`. At half-time, stats and commentary are read once, then wait for the second half. | LiveServiceTest |
| LV-5 | A game abandoned part-way stops its calls. A suspended one is watched for the restart. A game GOAL API never marks finished stops 2¼ hours after kick-off. | LiveServiceTest |
| LV-6 | Live refreshing pauses when fewer than `goal-api.reserve-calls` (50) are left today. | LiveServiceTest |
| LV-7 | Clear Data makes it forget the games it held. | LiveServiceTest |
| LV-8 | Live Stats only refresh while the app is running. | by design |

## Stats, timeline and commentary

| Id | Requirement | Checked by |
|---|---|---|
| LV-9 | Stats: shots, on target, xG, dangerous attacks, corners, possession, cards, and players' shots on target (most on target first). | LiveServiceTest |
| LV-10 | **xG is estimated** from shots (GOAL API has none): 0.12 inside the box, 0.035 outside, 0.76 per penalty. Without the shot split, no xG. | LiveServiceTest |
| LV-11 | The timeline has kick-off, goals (scorer, assist, penalty), cards, shots, substitutions and full time, in order, with stoppage time handled. | LiveServiceTest |
| LV-12 | A stats refresh reads the commentary too, so they're from the same moment. Commentary for the card is read every minute while live, unless live commentary is off. | LiveServiceTest |
| LV-13 | Only the feed behind a change is read again (a card or substitution reads just that feed). | LiveServiceTest |

## Line-ups, highlights, BBC

| Id | Requirement | Checked by |
|---|---|---|
| LV-14 | Line-ups are fetched only when asked (not before 90 minutes before kick-off), then saved and never asked again. Following a game saves them at no extra cost. | LiveServiceTest |
| LV-15 | Highlights are looked for only when asked, and one found is kept. | LiveServiceTest |
| LV-16 | The BBC live page is found by both teams' names, and its station (radio or TV) read. It's checked only while live, at most 4 times, 5 minutes apart. A game BBC doesn't cover is given up after 4 checks. | BbcScraperTest |

## Alerts

| Id | Requirement | Checked by |
|---|---|---|
| LV-17 | Goals, cards, penalties, kick-off, half-time, the second half and full time are spotted as they happen. A goal ruled out isn't celebrated. Opening the page mid-game shows nothing for what already happened. | goal-alert.test.js |
| LV-18 | A bet window is announced once, when its odds appear. | goal-alert.test.js |
