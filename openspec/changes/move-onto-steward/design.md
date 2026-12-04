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

| Action | Allowance | Cost | Mode | Priority | Settings name |
|---|---|---|---|---|---|
| refresh matches | GOAL | `each(1)` per competition and day | all or nothing | NORMAL | none |
| refresh matches: history | GOAL | per competition and season | step by step | OPTIONAL | none |
| refresh odds | Odds | `each(2)` per competition, up to | all or nothing | NORMAL | the bookmaker |
| extra markets | Odds | `each(1)` per market per match, up to | step by step | NORMAL | ticked markets |
| bet-window odds | Odds | `each(1)` per market ticked for the window | all or nothing | ESSENTIAL | the window's markets |
| watch match | GOAL | `each(n)` per refresh (n from what's ticked) | step by step | NORMAL | "every N min" + "commentary", "stats" |

The app still turns its settings into units (refreshes, competitions, markets); Steward adds them up, checks them,
and learns. Learnt costs need 3 runs under the same settings name, so the first matches show the app's own sum.

Following a game asks `steward.room(WATCH_MATCH, ...)` first: if a whole match doesn't fit, the app says so ("A full
match needs about 81 calls, 60 left today") before following it.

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
