## Why

`LiveService` is 1,472 lines and does six jobs: following games, loading the day's fixtures, refreshing live stats,
line-ups and highlights, commentary, and saving or loading its state. It holds most of the app's live bugs, and it's
hard to change one part without breaking another. `OddsCacheService` (730 lines) is next in line.

## What Changes

- Split `LiveService` into classes with one job each, behind the same endpoints and with the same behaviour:
  - `LiveFollowing`: ticks, follow / unfollow, limits;
  - `LiveFixtures`: the day's games, linking to saved games;
  - `LiveRefresher`: the scheduled refresh, what's due, the reserve, snapshots and announcements;
  - `LiveLineups`: line-ups, keepers, highlights;
  - `LiveCommentary`: commentary reads and moments;
  - `LiveState`: what's kept in memory, saving, loading, and Clear Data.
- `LiveService` stays as a thin facade, so the controllers don't change in this step.
- A new code-health rule: no Java class over 600 lines, checked by a test (as the UI kit's scripts already are).

Out of scope: behaviour changes, new features, the vendor model (`own-data-model-*`), and `OddsCacheService` (its own
change once this one shows the pattern).

## Capabilities

- **code-health** (new): the class-size rule.
- **live**: no requirement changes. `LiveServiceTest` must pass unchanged at every step.

## Impact

`service/LiveService.java` becomes about seven files in `service/live/`. `LiveServiceTest` and `LiveStatsControllerTest`
keep passing unchanged. This is the safety net, so no test is rewritten in the same step as the code it checks.
