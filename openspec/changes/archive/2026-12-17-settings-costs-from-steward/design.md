# Design

## Context

`settings-page.js` keeps `competitions`, `preMatchCredits`, `preMatchFavGames`, `oddsPerWindow` and works the Odds API
rows' units from them; `askSteward()` asks `/confirmation?units=` for the words. Toggle notes are literals ("· 1
credit", "2 calls per refresh"). Refresh options are saved on each change (`save()` → `/api/settings/odds`).

## Goals / Non-Goals

**Goals:** no price in the page; rows equal their pop-ups; one round of asking after each change.

**Non-Goals:** new settings; the GOAL API rows' counts (already the server's); the Football page.

## Decisions

- **Rows:** `odds`, `extra-markets` and `bet-window` rows read each list's `cost` total from `/calls`; "per match" for
  the bet window is Steward's price of `bet-window` with the ticked markets and `units` = the bet windows picked.
- **Toggles:** one price per kind of toggle, asked once per change and cached by its query: a market tile asks
  `extra-markets?markets=<key>`, Match Result `odds?markets=h2h,totals`, Live Odds `bet-window?markets=<ticked>`,
  Data Refresh and Commentary `live-refresh?commentary=…`.
- **Order:** a toggle's change is saved, then the rows and notes are asked again (one debounced round).
- **Action fields:** `Odds(@CostEach String markets)`, `ExtraMarkets(@CostEach String markets)`,
  `BetWindow(@CostEach String markets)`; places that make them pass the markets (OddsPlan's lists already know them).

## Risks / Trade-offs

- More small requests when Settings opens (about 8, all free, no API calls); cached per query while the page is open.
- Until the answers come, the notes show "–", as the rows do today.
