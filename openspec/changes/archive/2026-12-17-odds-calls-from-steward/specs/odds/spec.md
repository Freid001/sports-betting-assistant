## ADDED Requirements

### Requirement: Refresh Odds runs the server's list
Refresh Odds SHALL fetch from the saved choices (bookmaker, match result, Favourites or All, ticked markets): the
match result for each competition with games, then one call per match in scope with every ticked, offered market,
soonest kick-off first. The page SHALL send only the choice picked: All, or What Fits' count.

Checked by: `OddsPlanTest`, `football-page.test.js`

#### Scenario: What Fits
- **WHEN** Favourites' matches is picked with Both Teams to Score ticked, 3 favourites' matches are listed (Sat, Sun,
  Tue) and the person picks What Fits for 2
- **THEN** the server fetches Saturday's and Sunday's, 2 credits, and the page sent no match ids
