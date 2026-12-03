# Vendors: our own model with adapters *(planned)*

[← Specs](README.md) · Why: B9 (and the template's D14)

**For:** changing or mixing data vendors without touching the pages, the value check or the database.

## Today

| Vendor | Folder | Used for |
|---|---|---|
| The Odds API | `vendor/theoddsapi` | Odds (pre-match, extra markets, live at bet windows) |
| GOAL API | `vendor/goalapi` | Results, fixtures, tables' raw data, scorers, squads, head to head, crests, live stats, commentary, line-ups, highlights |
| BBC | `vendor/bbc` (scraper) | Whether a game is on BBC radio or TV |

## Requirements (planned)

| Id | Requirement |
|---|---|
| VN-1 | Pages, services, tables and `/api` use **our own records** (Match, Team, Standing, Squad, Scorer, Player, Price, LiveStats, TimelineEvent...), with our names, ids and formats (ISO-8601 UTC times, decimal prices). |
| VN-2 | Each vendor's field names appear only in its `vendor/<name>` folder, which converts into our records. |
| VN-3 | **Capability ports:** small interfaces (fixtures, standings, squads, scorers, line-ups, commentary, live stats, odds). A vendor implements only what it can do. |
| VN-4 | A provider is picked per capability in config (`football.providers.lineups: goal-api`). Vendors can be mixed. |
| VN-5 | A missing capability is normal: `GET /api/capabilities` reports it, pages hide it or say "not available with this provider", and its endpoint answers a clear 404. |
| VN-6 | The core needed is small: competitions, teams, fixtures and results with scores and kick-off times. Everything else is optional. |
| VN-7 | What we can work out ourselves (tables, form, head to head from saved games), we do, whatever the vendor sends. |

## Order

1. The template's generic provider pieces.
2. **Odds**: smallest model (match, bookmaker, market, price).
3. **Stats**.
4. **Live**, together with splitting `LiveService` (about 1,300 lines).

The planned trial for GitHub Spec Kit's full workflow (`specs/vendors/spec.md`, `plan.md`, `tasks.md`).
