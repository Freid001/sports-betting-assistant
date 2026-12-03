## Why

Every Live Stats endpoint answers `{"data": ...}` since `api-answers` (B21), but the data is still `LiveService`'s
maps, built by hand across about 2,000 lines of live code: nothing documents its shape, and a renamed key only shows
up as a broken page. Records give each answer a documented, checked shape, as the odds and stats already have.

## What Changes

Records in `model/live/LiveAnswers`, one group of endpoints at a time, each green and committed on its own, keeping
the JSON the live and match pages read (no page script changes unless a group needs one):

1. Line-ups, highlights and BBC coverage.
2. Commentary.
3. The followed games: state, today's games, track, follow.
4. A game's live stats, snapshots and timeline (`/match/{id}`, its events).
5. Post-match and replay.

Out of scope: renaming fields; how live data is fetched or saved.

## Capabilities

- **live**: modified: answers are records (behaviour unchanged).

## Impact

`model/live`, `LiveService` and its parts, `GoalMedia`, `BbcScraper`, `LiveStatsController`, their tests,
`docs/openapi.yaml`.
