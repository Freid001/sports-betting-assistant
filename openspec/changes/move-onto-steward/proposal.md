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
   answer read. The clients' own usage counting goes, and the app stops saving to `api_usage` (Quartermaster's table;
   retiring it there is a separate Quartermaster change).
3. **Priorities, kept to the two that matter.**
   - `ESSENTIAL`: odds at bet windows, with **20 Odds API credits kept for them** (only essential work spends those).
   - `OPTIONAL`: Refresh Matches' history (a one-off backfill): it stops at 20% left (`optionalFloor` 0.2), so it
     can't eat the calls a live game needs.
   - `NORMAL`: everything else. The only scheduled job is the live loop; everything else is a button.
   - Following a game first checks that a whole match fits (its learnt cost), and says so if it doesn't.
4. **Actions.** "refresh matches", "refresh odds" (up to 2 credits per competition), "extra markets" (up to 1 credit
   per market per match), "bet-window odds", and "watch match" (step by step, under its settings, e.g.
   "every 2 min, commentary"), so Steward learns what a match really costs.
5. **Cost lines from Steward.** One endpoint gives each action's line ("up to 24 credits · 380 left") and how many
   more fit ("about 3 more matches today"). The pop-ups show these instead of working them out themselves.
6. **"Show API costs" setting** (General card, off by default): a small badge on every button that spends calls,
   with its cost line ("2 calls", "up to 24 credits", "about 81 calls"). A user setting, not a debug tool.
7. **Settings APIs card** reads Steward (`/api/allowances`): left, limit, the reset, warnings.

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
`LiveService`, `LiveOddsAtPoints`, `StatsRefreshService`, `BettingApis`; a `V<n>__drop_api_usage.sql` migration;
one new `/api/costs` endpoint. JavaScript: `football-page.js`, `live.js`, `settings-page.js` read the cost lines; the
badges. Tests: each step tested with the fake server, no real calls. Docs: README, `docs/decisions.md`.
