## 1. Allowances and guards

- [x] 1.1 Two `Allowance` beans (GOAL API, The Odds API), each in its vendor folder; the Odds API's `usage()` through `/sports`
- [x] 1.2 `StewardGuard` on both clients; tests on the fake server: a refused call is never sent
- [x] 1.3 Remove the GOAL client's usage map and the app's saving to `api_usage` (Quartermaster's table: it drops it in
      its `V4__drop_api_usage.sql`); `BettingApis` reads Steward through the client
- [x] 1.4 `meta.usage` and the odds parts' credits from Steward (`OddsCredits`); the quota endpoint's free call is guarded

## 2. Priorities and actions

- [x] 2.1 Bet-window odds `ESSENTIAL` (20 credits kept); Refresh Matches' history `OPTIONAL`; the rest `NORMAL`
- [x] 2.1b Following a game checks a whole match fits first
- [x] 2.2 The live refresh (its commentary included) runs through `steward.run(...)` under its settings name
      ("every 2 min, commentary, 1 game"). Refresh Matches and Refresh Odds keep their own exact estimates: they
      work them out from what's saved, and their cost changes from run to run, so an average would be a worse guide
- [x] 2.3 Live refreshing pauses at Steward's reserve; `goal-api.reserve-calls` now sets that reserve (one number)

## 3. Cost lines and the setting

- [x] 3.1 The live state (`GET /api/football/live`) answers `matchCost`: a whole match's calls, what's left for
      normal work and how many more fit (no separate `/api/costs`: only the live refresh is learnt)
- [x] 3.2 The ▶ follow button's tooltip and Settings' GOAL API box say "N more today" from it. The Refresh Matches
      and Refresh Odds pop-ups keep their exact sums, their "left" already Steward's (group 1)
- [x] 3.3 Show API Costs (General, off): `api-costs.js` badges buttons marked `data-spends` / `data-cost`
      (Refresh Matches, Refresh Odds, ▶ follow, post-match FT, Fetch Line-ups)
- [x] 3.4 The Settings APIs card shows Steward's warnings from `/api/allowances` under each usage bar

## 4. Finish

- [ ] 4.1 Specs, README, `docs/decisions.md`; `.\run test` green; archive this change
