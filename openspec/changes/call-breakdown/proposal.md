# Proposal

## Why

Settings' GOAL API box says what each Refresh Matches part costs ("42 calls (max) per squads refresh") but not what
those calls are. The person wants to click a number and see every call behind it, what it's for, how important it is
and which would be cut first when the day's calls run short, so they can judge whether a refresh is worth it.

## What Changes

- **One list of calls for Refresh Matches.** A new `RefreshPlan` works out, from what's saved, every GOAL API call a
  refresh would make, in the order it makes them: per competition its teams list, fixtures, results (pages), table and
  top scorers, the other leagues' ones, then a squad per team playing in the next 2 weeks, soonest game first. Each call
  has its part (teams, fixtures, results, squads), a plain description ("Premier League · results, up to 3 pages"),
  what it's for ("form and goals for the model"), and whether it's **due now** or saved and skipped this time.
- The estimate (pop-up and Settings) counts from that list, and the refresh runs that list: the breakdown can't drift
  from what really runs. This also counts the top-scorer re-reads the estimate currently misses.
- **`GET /api/football/stats/breakdown?part=squads`**: the list for one part (or all), each with its priority (the
  part's Steward action in `BettingActions`: normal, optional, essential) and its place in What Fits' order. No API
  calls, no new table: worked out on demand from saved data.
- **Settings:** each Refresh Matches row's cost in the GOAL API box is a link. It opens a pop-up listing that part's
  calls grouped by competition (squads by kick-off), numbered in What Fits' order, with the part's priority as a badge
  and "due now" / "saved: skipped now" on each. The rows still price the refresh from fresh.
- **Template (Quartermaster):** the usage box's cost rows (`Footers.usage`'s `costs`) can carry an `onClick`, drawn as
  a link. Generic (any app can make a cost row explain itself); nothing betting-specific goes there.
- **Steward, used more fully (no Steward change):** each Refresh Matches part runs inside `steward.run(action, units,
  …)`, so Steward measures what it really spent and, after 3 runs, warns in Settings if a part costs more than a third
  off what was declared ("Possibly \"results\" costs about 9 calls, not 7 as declared"); and every planned call runs at
  its part's declared priority (`Steward.at`), not only History.

## Out of scope

- What was actually fetched last time (would need a table of past calls; traces only hold names and timings).
- The Odds API rows and the followed-match row (a match is Steward's learnt average, not a list).
- A "show me" link in Refresh Matches' own pop-up (easy follow-up: same endpoint, due calls only).
- History's calls (optional, own tick, not a Settings row).
- Calls made outside any declared action (e.g. a new button nobody declared): still counted in the total, but not
  attributed. A small Steward follow-up could report them ("12 calls today outside any declared action"), so a user sees
  where all of an API's usage went.

## Capabilities

### New Capabilities
(none)

### Modified Capabilities
- `stats`: Refresh Matches' calls come from one plan that the estimate, the breakdown and the run all use; a breakdown
  endpoint lists them.
- `app-settings`: the GOAL API box's Refresh Matches rows open the breakdown pop-up.

## Impact

- New `service/RefreshPlan.java` (keeps `StatsRefreshService` under 600 lines; it's 487 now), `model` records for the
  answer, an endpoint on `FootballStatsController` (`@Tag`/`@Operation`, `docs/openapi.yaml` regenerated).
- `StatsRefreshService.estimate()` and `run()` read the plan.
- `settings-page.js` (475 lines): rows become links; the pop-up in a new `static/js/pages/call-breakdown.js`.
- Template: `ui-bits.js` usage box cost rows (`onClick`), its test and the gallery example; a line in its spec.
- Descriptions are plain words; GOAL API endpoint names stay in `vendor/goalapi/`.
