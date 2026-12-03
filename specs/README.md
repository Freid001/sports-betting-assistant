# Specs

What the Sports Betting Assistant must do, one file per feature, written as built (3 Dec 2026). Each has its
requirements as checkable statements, the tests that check them, and what's not done yet. The "Why" ids (B1...) are
in [decisions.md](../docs/decisions.md).

Everything the template does (Setup, Settings, storage, keys, the API rules, debug tools, the UI kit) is specified in
the [template's specs](https://github.com/Freid001/java-local-app-template/tree/main/specs) and isn't repeated here.

| Feature | Spec |
|---|---|
| Principles: what the app will and won't do | [principles.md](principles.md) |
| Football page: the match list | [football-page.md](football-page.md) |
| Match page | [match-page.md](match-page.md) |
| Value check: chances, verdicts, recommended bets | [value-check.md](value-check.md) |
| Odds: Refresh Odds, bookmakers, extra markets, live odds | [odds.md](odds.md) |
| Stats: Refresh Matches, results, tables, squads | [stats.md](stats.md) |
| Live: following games, stats, commentary, line-ups, alerts | [live.md](live.md) |
| Predictions, Bets page and Model Accuracy | [predictions.md](predictions.md) |
| The app's settings | [settings.md](settings.md) |
| Vendors: our own model with adapters *(planned)* | [vendors.md](vendors.md) |
| Horse Racing | *placeholder page only; no spec yet* |

## Rules for these files

- **Requirements only:** checkable by a test, or by looking. How it works goes in the README, why goes in
  `docs/decisions.md`.
- **Change the spec in the same commit as the code.** Name the test that checks it.
- **Ids stay put.** A removed requirement is struck through, not renumbered.
- **A new feature gets its spec file before it's built,** with requirements marked *(planned)*. For a big one, use a
  folder (`specs/<feature>/spec.md`, `plan.md`, `tasks.md`), in the GitHub Spec Kit style.
