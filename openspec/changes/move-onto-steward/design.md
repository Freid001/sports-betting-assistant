## Allowances

| | GOAL API | The Odds API |
|---|---|---|
| Limit | 1,000 calls a day | 500 credits a month |
| Reserve | 50 (today's `goal-api.reserve-calls`) | 20, for bet windows |
| Headers | `Headers.X_RATELIMIT` | `Headers.left("x-requests-remaining").withCost("x-requests-last")` |
| Catch-up | its answers | `usage()`: the free `/sports` call (today's quota check) |
| Optional floor | 0.2 | 0.2 |

Kept in the app's database (SQLite): Quartermaster's migrations already made Steward's tables. Tests set
`steward.catch-up-on-start: false`, so starting a test context never calls the fake server unasked.

## Priorities and actions

| Work | Allowance | Priority | How its cost is known |
|---|---|---|---|
| bet-window odds | Odds | ESSENTIAL: may spend the 20 credits kept spare | the app's sum (1 per market) |
| Refresh Matches' history | GOAL | OPTIONAL: stops at 20% left | the app's sum (per competition) |
| a live refresh (commentary included) | GOAL | NORMAL | learnt: `BettingActions.LIVE_REFRESH`, step by step, under "every 2 min, commentary, 1 game" |
| everything else (Refresh Matches, Refresh Odds, extra markets) | both | NORMAL | the app's own exact sums |

Only the live refresh is learnt. Refresh Matches and Refresh Odds work out exact costs from what's saved, and those
change from run to run, so an average of past runs would be a worse guide than the sum. A live refresh repeats under
the same settings, so after 3 runs Steward's average replaces the declared 2 calls a game.

Following a game first checks a whole match fits (`LiveCosts`): the likely cost of a refresh for one game times the
refreshes a match takes (2 hours at the refresh rate), against what's left for normal work. If it doesn't fit, the
app says so ("A full match needs about 48 GOAL API calls, 40 left today") and follows nothing. No hold is taken yet.

Live refreshing pauses at Steward's reserve, which `goal-api.reserve-calls` (50) sets: one number, not two.

## Cost lines

`GET /api/costs?action=watch-match&units=45&settings=every 2 min, commentary` answers Steward's `estimate` and `room`:

```json
{"data": {"line": "about 81 calls · 262 left", "fits": true, "more": 3, "moreLine": "about 3 more (81 calls each, 262 left)"}}
```

The pop-ups keep their layout (each part, the plan, the reset) but take the numbers from here.

## The Show API costs setting

A General row, off by default. When on, every button that spends calls gets a badge from `/api/costs` (refreshed
when the allowance changes). Buttons say which action they are with `data-action` and `data-units`, so one small
script draws all the badges. It's a user preference, so it follows the setting rules, not the debug ones.

## Dropping api_usage

`api_usage` is Quartermaster's table, so the app just stopped writing to it, and Quartermaster drops it
(`V4__drop_api_usage.sql`): nothing reads or writes it any more. Steward keeps the numbers, in its own tables.

## Risks

- **Pop-up numbers change slightly:** Steward reads real costs (`x-requests-last`), the old sums were estimates.
  That's the point, but the tests' expected numbers move with it.
- **History stops earlier than before:** at 20% left. Tunable per allowance.
- **Priorities that never matter:** kept to two on purpose; easy to change once we see real use.
