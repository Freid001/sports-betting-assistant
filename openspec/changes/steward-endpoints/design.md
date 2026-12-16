## Context

Steward 0.12 endpoints: an annotated HTTP interface per API; Steward knows each call's cost, when it's due (fetch log,
`@StaleAfter`), what to repeat it for (`@ForEach`), and lists it with why it isn't due. Steward's web API serves
balances, confirmations and calls lists. The app's hand-written classes duplicate this.

## Decisions

1. **One part at a time, each ending green:** fixtures → squads and results → odds → remove the old classes. The old and
   new paths never both run for one part.
2. **Vendor names stay in `vendor/`.** The interfaces live there; `service/` asks Steward's plans by action name.
3. **Save through the existing tables** (`@SaveWith` into the repositories). A failed or empty answer saves nothing
   (the "never wipe saved data" rule), checked by a test per part.
4. **`OddsCredits` → `steward.balance("odds-api").remaining()`.** The "provider's last answer" fallback is no longer
   needed: Steward reads every answer's headers.
5. **`LiveCosts` → a plan:** live refresh × refreshes per match → `confirmation()`; the follow button uses its `ask`
   and line. Steward still learns the live refresh's cost.

## Risks / Trade-offs

- The breakdown pop-ups' words now come from Steward. Task 4.0 compares groups and lines per part, so the person sees
  the same pop-ups.

- Steward's due rule must match today's exactly or a refresh calls more than before. Each part's test compares the
  calls Steward plans with today's `RefreshPlan` for the same saved data before the old class goes.
