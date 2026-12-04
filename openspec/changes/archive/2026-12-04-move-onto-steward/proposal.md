## Why

The app counts its API usage itself: each client keeps its own usage map, `api_usage` saves it, and the pop-ups work
out costs in JavaScript. Steward (0.1.0, now a dependency) does all of this, better: it checks a call before it's
sent, reads the vendor's own numbers, puts important work first, learns what a match really costs, and says how many
more fit. Moving onto it removes code here and makes every cost line come from one place.

## What changes

1. **Two allowances.** GOAL API: 1,000 calls a day, 50 kept spare, `X-RateLimit-*` headers. The Odds API: 500
   credits a month, 20 kept for bet windows, `x-requests-remaining` and `x-requests-last`, caught up through the free
   sports call (`usage()`).
2. **Guarded clients.** `StewardGuard` on both clients' `RestClient`: every call checked before it's sent, every
   answer read. The clients' own usage counting goes, and the app stops saving to `api_usage` (Quartermaster's table:
   Quartermaster drops it).
3. **Priorities, kept to the two that matter.**
   - `ESSENTIAL`: odds at bet windows, with **20 Odds API credits kept for them** (only essential work spends those).
   - `OPTIONAL`: Refresh Matches' history (a one-off backfill): it stops at 20% left (`optionalFloor` 0.2), so it
     can't eat the calls a live game needs.
   - `NORMAL`: everything else. The only scheduled job is the live loop; everything else is a button.
   - Following a game first checks that a whole match fits (its learnt cost), and says so if it doesn't.
4. **One learnt action: the live refresh.** Each live refresh, its commentary included, is a Steward run under its
   settings ("every 5 min, commentary, 1 game"), so Steward learns what a refresh, and so a match, really costs.
   Refresh Matches and Refresh Odds keep their exact sums (worked out from what's saved before they start); Steward
   still counts what they really spend.
5. **What a match costs.** The live state answers `matchCost` (a whole match's calls, what's left, how many more fit).
   The ▶ follow button and Settings' GOAL API box show it. No separate `/api/costs` endpoint: only the live refresh is
   learnt, and the other pop-ups' sums are already exact.
6. **"Show API Costs" setting** (General card, off by default): a small badge on every button that spends calls, with
   its cost ("1 call", "~72 calls") or the API's name when the cost is in its pop-up. A user setting, not a debug tool.
7. **Settings APIs card** shows Steward's warnings (`/api/allowances`) under each usage bar.
8. **One reserve number.** `goal-api.reserve-calls` sets the calls Steward keeps spare on GOAL API.

Out of scope: a hold (setting a game's calls aside while it's followed: a possible Steward 0.2 feature, if a
game ever runs short); changing what is fetched or when (bet windows, refresh rates); Steward's metrics or `/actuator/steward`
(the app has no dashboard); moving off SQLite.

## Capabilities

- **app-settings**: modified (APIs card from Steward; the Show API costs setting).
- **betting-safeguards**: modified (cost lines from Steward; nothing sent that Steward refuses).
- **odds**: modified (quota from Steward; `meta.usage` from Steward; priorities).
- **live**: modified (refreshing pauses at Steward's reserve; "about N more matches").

## Impact

Java: `config/` (two `Allowance` beans, actions), both vendor clients (guards; usage maps removed), `OddsCacheService`,
`LiveService`, `LiveOddsAtPoints`, `StatsRefreshService`, `BettingApis`; Quartermaster drops `api_usage` (its `V4`);
`LiveState.matchCost`. JavaScript: `live.js` and `settings-page.js` show the match cost; `api-costs.js` draws the
badges. Tests: each step tested with the fake server, no real calls. Docs: README, `docs/decisions.md`.
