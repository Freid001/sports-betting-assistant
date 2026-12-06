# Proposal: every cost from Steward

## Why

The costs the user sees come from four places that can disagree: Refresh Matches from the server's own estimate,
Refresh Odds and Post-Match worked out in the page scripts, Look for Highlights and the bet windows hard-coded, and only
▶ follow from Steward. Each has its own wording and its own idea of what's left. The rule "no call without its cost
shown first" is only as good as those numbers, so they should come from one place that also does the counting:
Steward 0.3, which the app already uses for the usage boxes and the priorities. Steward 0.3 adds `Offer` (whether to
ask, why, the choices with their costs) and `Plan` (several actions added up), made for exactly this.

## What Changes

- **The app describes, Steward answers.** For each piece of work the app names a Steward `Action` (API, unit cost or
  learnt, priority) and how many units (squads due, competitions, markets, feeds). Steward gives everything the user
  sees: the cost line ("75 calls", "1 call", "about 72 calls"), what's left, whether it fits, and the choices.
- **The template's offers** (Quartermaster's `steward-offers` change, built first): the app declares its actions as
  beans, and every pop-up and Show API Costs badge reads the template's offer answer and draws it with the kit's
  `UI.offer`; the page scripts stop adding up costs themselves, and the app's own badge script and setting go (the
  template's Show API Costs keeps the same key).
- **Pop-ups from `Offer`:** Refresh Matches (a `Plan`: Teams, Squads, Fixtures, Results, History), Refresh Odds and
  Refresh Markets, Post-Match (its ticked feeds), Look for Highlights, ▶ follow. Each shows Steward's choices: All,
  What Fits, Important Only (a plan's normal parts without the optional ones), Not Now. Refresh Matches always asks
  (GOAL API's `ask-above: 0` for it, as now).
- **Settings' API boxes** (GOAL API Usage, The Odds API Usage): every cost line and the Low / Medium / High badge
  from the same offers as the pop-ups, not the page's own text and sums.
- **▶ follow** stays Steward's numbers: its learnt refresh × a match's refreshes, against what Steward says is left.
- **Bet windows** keep running by themselves (essential), priced by Steward: 1 credit per ticked market.
- **The Odds API's count** also reads `x-requests-used`; an out-of-credits answer stops calls through its own "0 left"
  headers (no 401 rule: a bad key may answer 401 too, and mustn't block the month).
- **Squads** are fetched again only for teams that have played since their squad was saved (a player's season stats
  only change when his team plays), not every 3 days.
- **Unchanged on purpose:** Steward runs stay on the live refresh only, and only the live refresh is learnt.
- **Optional work that's stopped** (History, a squad left out by What Fits) says so in the pop-up's result.

## Capabilities

### New Capabilities
- (none)

### Modified Capabilities
- `betting-safeguards`: Cost shown before spending: every cost and choice is Steward's, in one wording.
- `app-settings`: Show API Costs: each badge is Steward's number for that button.
- `live`: A whole match fits / What a match costs is shown: Steward's numbers (its learnt refresh × a match's refreshes).
- `odds`: Quota: `x-requests-used` read, 401 marks the month used up.
- `stats`: Squads: re-fetched only after the team has played (the spec's "kept for a month" doesn't match the code's
  3 days today; this replaces both).

## Out of scope

- Anything that runs by itself that doesn't already (scores and pre-match odds stay on their buttons).
- Changes to Steward. If `Offer` or `Plan` turns out to miss something, that's a Steward change of its own first.
- Running Refresh Matches, Refresh Odds or Post-Match as Steward runs, and learning their costs: kept as they are.
- The kit's pop-up look (Quartermaster's usage box stays as it is; only where its numbers come from changes).
- Paid plans: costs past the free tiers aren't offered.

## Impact

- Server: `config/BettingActions` (an action per piece of work), `StatsRefreshService` (Plan instead of its own
  Estimate), `OddsCacheService`/`OddsRefresh`/`OddsExtras`, `LiveCosts`, a cost answer in a controller with `@Tag` and
  `@Operation`, `OddsApiAllowance` headers.
- Pages: `football-page.js`, `live-post-match.js`, `live.js`, `match-media.js`, `api-costs.js`, `settings-page.js`.
- Tests: the pop-up tests' expected numbers move to the server's answer; FakeServer only, no real calls.
- Docs: `docs/api-calls.md`, a decision replacing B24's "keep their own sums".
