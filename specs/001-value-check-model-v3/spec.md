# Feature Specification: Value Check Model v3

**Feature Branch**: `001-value-check-model-v3` (work stays on `bet-assistant`)

**Created**: 2026-12-03

**Status**: Draft, for review

**Input**: "Fix confidence and switch to Shin's method; use all the games with recency weighting, so the extra data
counts as it arrives; a one-off fetch of last season's results plus the missing matchdays, with the cost checked
first."

**Changes**: [value-check.md](../value-check.md) (as built: model 2026-11-27) · **Rules**: Betting Framework §2, §5.3
· **Constitution**: III (Honest Estimates), IV (Spend Nothing Unseen), VII

## Why

Writing the value check's spec in full turned up three problems:

1. **Confidence can never pass Medium.** The model is given at most 10 games a side, but High needs 12 and Very High
   20. The £10 stake (Great Value at High confidence) can't appear.
2. **Long shots look too good.** The bookmaker's margin is taken off every outcome evenly, but bookmakers load more of
   it onto long shots (the favourite–longshot bias). A 15.0 shot then starts too high, and a small nudge reads as
   "Great Value" (+16%).
3. **Too little history, and some of it thrown away.** On 3 Dec, the 119 saved teams had a median of 5 finished games,
   and none had 10 home games. Premier League matchdays 1–5 are missing, and last season isn't saved at all. As the
   season goes on, a cut-off of 10 games will discard data we have.

## User Scenarios & Testing *(mandatory)*

### User Story 1 - A confidence label that means something (Priority: P1)

As someone deciding on a bet, I see a confidence level that reflects how much data the estimate rests on, from Very
Low to Very High, so I can trust the verdict and its stake accordingly.

**Why this priority**: today the top two levels are dead, and the stake rules that depend on them never apply.

**Independent Test**: give the model 12 recent games for each side, and it reports High. With 20, Very High.

**Acceptance Scenarios**:

1. **Given** each side has 14 saved games in the last year (at the venue the model uses), **When** the match is
   checked, **Then** confidence is **High** (12+), and a Great Value outcome suggests £10.
2. **Given** one side has 6 games and the other 25, **When** checked, **Then** confidence is **Low** (the fewer
   counts: 4–7).
3. **Given** a game played more than 365 days ago, **When** the model counts games, **Then** it isn't counted or used.

---

### User Story 2 - Fair chances that don't flatter long shots (Priority: P1)

As someone looking for value, I want the bookmaker's real view of each outcome, with its margin removed the way
bookmakers actually build it in, so long shots aren't made to look like value.

**Why this priority**: a wrong "Great Value" badge on a long shot is the most misleading thing the app can show.

**Independent Test**: odds of 1.25 / 6.0 / 15.0 give fair chances of about 78.5% / 15.7% / 5.8% (not 77.4% / 16.1% /
6.5%).

**Acceptance Scenarios** (Shin's method, worked with the real formulas):

1. **Given** odds 2.0 / 3.5 / 4.0, **When** the margin is removed, **Then** the fair chances are **48.7% / 27.4% /
   23.9%** (even split: 48.3% / 27.6% / 24.1%). The margin is still 3.6%.
2. **Given** odds 1.25 / 6.0 / 15.0 and a model of 60% / 20% / 20% at Medium confidence, **When** checked, **Then**
   the 15.0 shot is **7.0%, +4.4%: Fair Price** (was 7.7%, +16.1%, Great Value). The draw is 18.2%, +9.0%, Good
   Value. The favourite is 74.9%, −6.4%, Small Cost (likely, slightly short).
3. **Given** odds 2.0 / 3.5 / 4.0 and a model of 60% / 22% / 18% at Medium, **Then** home is **53.7%, +7.3%: Good
   Value** (was 53.3%, +6.6%: the verdict holds).
4. **Given** a two-way market at 1.91 / 1.91, **Then** both are 50%. **Given** 1.8 / 2.0, **then** 52.8% / 47.2%.
5. **Given** prices that add up to 100% or less (no margin), **Then** the chances are simply scaled to 100%.

---

### User Story 3 - Every saved game counts, recent ones most (Priority: P2)

As the season goes on, the model uses every saved game from the last year, each weighted by how recent it is, so
more data steadies the estimate and current form still matters most.

**Why this priority**: it pays off more each week, but it isn't urgent this early in the season.

**Independent Test**: a team's goals of 3, 1 and 0, played 7, 60 and 200 days ago, give a weighted average of **1.86**
goals (plain average 1.33). The weights are 0.96, 0.68 and 0.27.

**Acceptance Scenarios**:

1. **Given** a game played *d* days before the match, **When** weighted, **Then** its weight is e^(−0.0065 × d): about
   0.82 at a month, 0.50 at 107 days (the half-life), 0.27 at 200 days, and 0.09 at a year.
2. **Given** a side with 5 or more home games in the last year (or, for the away side, away games), **When** the model
   runs, **Then** it uses all of them, weighted. Otherwise it uses all games at any venue, weighted, with home
   advantage added back (×1.15 home, ÷1.15 away), as now.
3. **Given** 25 home games saved for the home side, **When** checked, **Then** all 25 are used (not the last 10), and
   confidence is Very High if the other side has 20+ too.
4. The match page's note says what was used, e.g. "14 home games for Arsenal (last year, recent ones count most)".

---

### User Story 4 - Fill in the history, with the cost shown first (Priority: P2)

As the user, I can fetch last season's results and any missing games for my tournaments' leagues in one go, seeing
exactly how many GOAL API calls it will use before anything is spent.

**Why this priority**: it gives the model a full year of history now, and again every August.

**Independent Test**: with a fake GOAL API, the history fetch for one league pages back through this season and last
season and saves them, and the pop-up's estimate matches the calls made.

**Acceptance Scenarios**:

1. **Given** the Refresh Matches pop-up, **When** I open it, **Then** a **History** choice shows "Last season and any
   missing games: about N calls (100 games a call)", per league, and the calls left today.
2. **Given** I tick History and refresh, **When** it runs, **Then** each league's results are read back page by page
   until the start of last season (1 July a year before this season's start), and every finished game is saved,
   including any missing from this season.
3. **Given** a league's history was fetched, **When** I open the pop-up again, **Then** that league costs 0, and
   History is off for it until next season.
4. **Given** fewer calls left than the history needs plus the reserve kept for live games, **Then** History is greyed
   out with the reason.
5. **Given** GOAL API stops answering part-way, **Then** what was fetched is kept, it isn't marked complete, and the
   pop-up says it can be continued.

### Edge Cases

- A promoted or relegated team's last season was in another division: its games still count, weighted by age. *(See
  Assumptions.)*
- A side with no saved games: no model, as now.
- Cup and Champions League games count like league games, as now.
- Margin removal for a market with more outcomes than the bookmaker lists (e.g. correct score without "any other"):
  same as now, the listed outcomes are scaled to 100%.
- Player markets (anytime scorer) aren't a set adding up to 100%: they keep their own margin estimate, unchanged.
- A game with no kick-off date: not used.

## Requirements *(mandatory)*

### Functional Requirements

- **FR-001**: Fair chances MUST be worked out by **Shin's method** in every place the bookmaker's margin is removed from
  a set of outcomes adding up to 100%: Match Result, goals lines, BTTS, first-half result, HT/FT, correct score, the
  Football list, the in-play predictions and the prediction log.
- **FR-002**: Shin's method MUST find the insider share *z* (0 ≤ z < 0.5) for which the chances
  pᵢ = (√(z² + 4(1−z)·πᵢ²/Π) − z) ÷ (2(1−z)) add up to 1, where πᵢ = 1/oddsᵢ and Π = Σπᵢ. With Π ≤ 1, scale evenly.
- **FR-003**: The margin shown stays Π − 1.
- **FR-004**: The goals model MUST use every finished game in the 365 days before the match, each weighted by
  e^(−0.0065 × days before the match), in place of the last 10.
- **FR-005**: Venue choice stays as now (5+ venue games, else any venue with ×1.15 / ÷1.15), counted over the last 365
  days.
- **FR-006**: **Confidence** MUST come from the number of games used by the side with fewer: 20+ Very High, 12+ High,
  8+ Medium, 4+ Low, otherwise Very Low. Caps unchanged (2, 3 and 5 points).
- **FR-007**: The Goals profile shown on the match page (scored, conceded, over 2.5...) MUST still use the last 10
  games, unweighted, so it stays easy to read. Only the model is weighted.
- **FR-008**: The model version MUST change (to `2026-12-03`), so the prediction log compares v2 against v3.
- **FR-009**: The Refresh Matches pop-up MUST offer **History** per league, with its estimated calls, and MUST spend
  nothing until the user refreshes with it ticked.
- **FR-010**: A history fetch MUST read results back to the start of last season, save every finished game (adding,
  never deleting), and record per league and season that it's complete.
- **FR-011**: The history fetch MUST respect the live reserve (`goal-api.reserve-calls`) and stop cleanly when calls run
  out, keeping what it saved.
- **FR-012**: No call to GOAL API is made by this change's tests or by building it. Tests use the fake server.

### Key Entities

- **Weighted game:** a finished game seen by one team (goals for, against, home or away, kick-off), plus its weight.
- **Confidence level:** name, minimum games, cap (unchanged).
- **History fetch:** per league and season: complete or not, games saved, calls used.

## Success Criteria *(mandatory)*

### Measurable Outcomes

- **SC-001**: Every acceptance scenario above is a passing test.
- **SC-002**: In a backtest on saved results (each game predicted from earlier games only), v3's Match Result log loss
  is **no worse** than v2's. If it's worse, the weighting isn't switched on.
- **SC-003**: On the saved odds, fewer long shots (under a 20% fair chance) are marked Great Value under v3 than
  under v2.
- **SC-004**: With history fetched, the median number of games used per side goes from about 5 to 30 or more.
- **SC-005**: Over the next 100 logged games, v3's calibration on the Model Accuracy card is at least as good as v2's.

## Assumptions

- The half-life of about 107 days (ξ = 0.0065 a day) is the one used in the Dixon–Coles football model. It's a
  standard starting point, to be tuned only once the prediction log has enough games.
- Games from another division (promoted or relegated teams) aren't adjusted for in v3. If the backtest shows these
  teams are badly predicted, that's a later change.
- GOAL API's `/leagues/{id}/results` pages back past this season's start (the app already sees "last season reached").
  How far back it goes is checked during the build against the fake server's recorded answer, and on the first real
  run, whose cost is shown first.
- Under the Framework, rule and model changes take effect from the next day.
