# Design

## Context

Today (5 Dec 2026) only three things go through Steward 0.3: the usage counts (`AllowanceInterceptor` on both clients,
corrected from the APIs' headers), the priorities (`available(...)`, essential bet windows, optional History) and the
live refresh's learnt cost (`LiveCosts`, `likely(...)`). Every other number is the app's: `StatsRefreshService.estimate()`
(Refresh Matches' parts), sums in `football-page.js` (Refresh Odds), `live-post-match.js` (Post-Match feeds) and
hard-coded 1s (Look for Highlights, the bet windows' "1 credit per market"). Decision B24 chose this; this change
replaces it. Steward 0.3 already has what's needed: `Action` (cost per unit, priority, step-by-step, "up to"), `Plan`
(several actions, `items()`, `total()`), `Offer` (ask, why, choices) and `Units.of(...)` for the wording.

## Goals / Non-Goals

**Goals:**
- One source for every cost the user sees: a pop-up, its button's badge and the server's refusal say the same number
  in the same words.
- The app keeps counting what only it knows (squads due, competitions with games, ticked markets, ticked feeds) and
  hands those counts to Steward as units.

**Non-Goals:**
- No Steward changes. If a gap appears (e.g. a plan's item that is itself "up to"), it's raised as a Steward change.
- No new work that runs by itself; no change to the pop-ups' look.

## Decisions

1. **An action per piece of work, in `config/BettingActions`.** Refresh Matches' parts (teams, fixtures, results per
   competition, squads, history: optional), Refresh Odds (credits per competition and market), Refresh Markets (per
   game and market), Post-Match feeds, Look for Highlights, bet-window odds (essential), live refresh (as now). Costs
   that are exact stay exact (`Cost.each(n)`); only the live refresh is learnt. *Alternative:* let Steward learn them
   all: rejected, the exact ones are known and learning would only blur them.
2. **The template answers the cost; pages don't add up.** The actions are beans, so Quartermaster's offer answer
   (`/api/allowances/offer`, from its `steward-offers` change) prices them; the pop-ups draw it with `UI.offer`, and
   the kit's badges replace `api-costs.js`. The app only works out the units (squads due, ticked markets, ticked
   feeds) and passes them. *Alternative:* the app's own cost endpoint: rejected, every app would build one.
3. **Refresh Matches is a `Plan`.** Its parts become plan items, so All / What Fits / Important Only come from
   `plan.offer()`; `StatsRefreshService.estimate()` becomes the units it hands over (squads due, competitions due) and
   its own cost sums go. GOAL API keeps `ask-above: 0` for it: Refresh Matches always shows its pop-up.
4. **What Fits for squads** runs the squads in order of next kick-off, so the soonest games' squads come first.
5. **▶ follow** stays Steward's likely cost of one refresh (learnt) × the refreshes in a match, against Steward's
   available. Not `room(...)`: a learnt run is one refresh, so room would price a whole match as one refresh.
6. **Odds headers:** `Headers.left("x-requests-remaining").withUsed("x-requests-used").withCost("x-requests-last")`.
   No used-up rule on 401: The Odds API documents neither status, and a bad key may answer 401 too; out of credits
   comes with "0 left" headers, which stop calls on their own.
7. **Squads "played since":** due when the team has a FINISHED game after its squad's saved time and a game in the
   next 14 days; no squad saved yet: due.

## Risks / Trade-offs

- **Many tests' expected numbers move** (pop-ups, badges): they're asserted against the server's answer, faked in the
  page tests. Worth it: today those tests check each page's own arithmetic.
- **A pop-up now needs the server for its numbers**: if the cost answer fails, the pop-up says so and its OK stays off
  (never a guess).
- **"Played since" depends on results being saved**: a team whose result isn't saved yet (Refresh Matches not run since
  its game) looks unplayed, so its squad waits one more Refresh Matches. Results run before squads in the same refresh,
  so in practice it's caught in the same run.
