# Rules for working on the Sports Betting Assistant

This app is built on the **java-local-app-template**. Its rules apply here too: read the template's `CLAUDE.md`
(`../java-local-app-template/CLAUDE.md`, or on GitHub). This file adds only what's specific to this app. If a request
goes against a rule, say so and ask.

## What this app is

A personal research tool: it compares a bookmaker's odds with chances worked out from team stats, shows which prices
look like value, and follows live match stats. It follows the **Betting Framework Spec** (Claude project
*Gambling*), whose value rule (+5% or better) and avoided markets the app enforces.

## Never

- **Never place bets or sign in to a bookmaker.** The app is read-only. Bets are placed by hand.
- **Never put an API key** in `application.yaml`, a `.env` file, a test, a log or a commit. Keys are entered in
  Settings and read through `SettingsService.apiKey(...)`. Never print one.
- **Never commit** `data/`, `*.db`, `*.log` (`build.log`, `run.log`), `.env` or `target/`.
- **Never call a real API from a test, or while working, unless asked.** The Odds API has 500 credits a month and
  GOAL API 1,000 calls a day, and they're the user's. Tests use the fake server (`support/FakeServer`).
- **Never spend calls without showing the cost first.** Any new feature that calls a vendor shows its cost in the pop-up
  that starts it.
- **Never let a failed or empty vendor answer wipe saved data.**
- Don't make long shots look like value: keep the value check's limits (a fifth of the bookmaker's chance, at most
  5 points) unless the user decides otherwise.

## Where things go

Laid out by role, like the template:

```
config/      application.yaml's settings as records; BettingApis (the API keys); BettingUi (nav items and slots)
controller/  pages and /api endpoints
service/     the work (refreshes, live, odds at bet windows)
repository/  all SQL (JdbcClient), one per area
model/       our own football model (grows with the vendor work)
vendor/      one folder per outside source: goalapi/, theoddsapi/, bbc/. Vendor field names stay in here
templates/betting/, static/js/{shared,pages,match,live}/
```

- Tables: new Flyway files in `db/migration` (`V2__...`). Never edit `V1__tables.sql`.
- Pages are built from the template's kit (`UI`, `Cards`, `Footers`), not hand-written markup.
- The value check lives in `static/js/shared/` and is tested in `value-check.test.js`. Changing a rule there is a
  model change: add a decision, and note the model version.

## Every change

1. Change the feature's file in `specs/` in the same commit (a new feature gets its spec first).
2. Add a test that would have caught the problem.
3. Run `.\run test` from `C:\Users\firei\Projects` (builds the template first). JavaScript only:
   `node --test "src/test/js/*.test.js"`.
4. Commit locally as `freid001 <freid001@users.noreply.github.com>`. **Push only when asked**, to `bet-assistant`.
5. Update the README when what the user sees changes, and `docs/decisions.md` when something's decided.

## Where things are

- What it does and how to run it: `README.md`.
- What it must do: `specs/` (one file per feature).
- Why: `docs/decisions.md`, plus the template's `docs/decisions.md`.
- The betting rules themselves: the Betting Framework Spec (Claude project *Gambling*).

## Spec Kit (spec-driven development)

GitHub Spec Kit (v1.4.7) is installed: `.specify/` (templates, scripts, and the constitution in
`.specify/memory/constitution.md`) and the `/speckit-*` skills in `.claude/skills/`.

- **New feature or behaviour change:** `/speckit-specify` → (`/speckit-clarify`) → `/speckit-plan` → `/speckit-tasks`
  → `/speckit-implement`. It writes `specs/NNN-name/spec.md`, `plan.md` and `tasks.md`.
- **Small fix:** edit the feature's spec file and add a test. No full flow needed.
- The as-built specs (`specs/<feature>.md`) describe what exists. When a numbered feature is done, fold its
  requirements into the as-built file.
- Spec Kit's scripts don't create git branches here: work stays on the current branch.
