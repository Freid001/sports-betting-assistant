# odds Specification

## Purpose
The bookmaker's prices from The Odds API (500 credits a month), fetched as cheaply as possible and kept.

## Requirements

### Requirement: Refresh Odds
Refresh Odds SHALL fetch the match result for every match in the configured tournaments, skip tournaments without fixtures for free, list coming matches for free first, keep the extra markets, and drop only matches no longer listed before kick-off (called off). A match that has kicked off SHALL keep its saved odds, for the match page after the game. A failed refresh SHALL keep the saved odds.

Checked by: `OddsCacheServiceTest`

#### Scenario: No fixtures
- **WHEN** the Nations League has no games in the next 30 days
- **THEN** it costs nothing and isn't asked for

#### Scenario: Kept after kick-off
- **WHEN** Arsenal v Chelsea (Sky Bet 1.8 saved) kicked off an hour ago and the next Refresh Odds no longer lists it
- **THEN** its 1.8 stays saved; a match not listed 3 days before its kick-off is dropped

### Requirement: One bookmaker at a time
The bookmaker (Sky Bet, Betway, Paddy Power or William Hill) SHALL be picked in Refresh Odds and kept on the server for the whole app, each bookmaker's prices kept separately. Off SHALL ask for no odds and disable Refresh Odds.

Checked by: `OddsCacheServiceTest`, `football-page.test.js`

#### Scenario: Switch
- **WHEN** Betway is picked after Sky Bet prices were saved
- **THEN** the Sky Bet prices are still there for when Sky Bet is picked again

### Requirement: Extra markets
Extra markets SHALL be ticked per market (each "up to N credits", with a total) for Off, ★ Favourites' matches or All. Only ticked, offered markets SHALL be fetched and replaced. They SHALL use the credits left and then stop, reporting failed matches and stopping on a rate limit.

Checked by: `OddsCacheServiceTest`, `football-page.test.js`

#### Scenario: Not offered
- **WHEN** corners are ticked and Sky Bet doesn't offer them
- **THEN** corners are greyed out and not asked for

### Requirement: Live odds at bet windows
At each saved timeline point, the markets ticked in Settings SHALL be fetched and kept by point, as essential work
(they may spend the 20 credits Steward keeps spare). No Refresh Odds SHALL be needed first: a game with no Odds API id
is found in the free events list. An empty answer SHALL keep that point's odds; a game not listed SHALL be skipped.

Checked by: `OddsCacheServiceTest`, `LiveOddsAtPointsTest`, `live-ui.test.js`, `match-page.test.js`

#### Scenario: No odds saved before
- **WHEN** Brentford v Manchester City reaches 30' and Refresh Odds was never run for it
- **THEN** it's found in the events list (no credits), and the 30' odds are fetched and saved as for any game

#### Scenario: Linked while the page is open
- **WHEN** the match page was opened before the game had an Odds API id, and the HT window then finds and links it
- **THEN** the open page reads the id again (no API call) and shows the HT odds without a reload

#### Scenario: Window odds without pre-match odds
- **WHEN** Refresh Odds never ran for the game and 60' is picked on its match page
- **THEN** the Bets card shows the odds the 60' window saved, not "No Sky Bet odds yet" (Pre-Match still says so)

#### Scenario: Post-Match
- **WHEN** a finished game's Post-Match Analysis is loaded
- **THEN** no odds are fetched (the time to bet has gone), and its pop-up says the saved pre-match and bet-window odds are shown

#### Scenario: Empty answer
- **WHEN** the 60' fetch comes back empty
- **THEN** the 60' odds saved earlier are kept

#### Scenario: Low on credits
- **WHEN** 10 credits are left, 20 kept spare
- **THEN** a bet window's odds are fetched, while testing the live markets is refused ("kept spare")

### Requirement: The key in a header
Every call to The Odds API SHALL send the key in the `x-api-key` header, never in the address, so it stays out of
logs (the app's, a proxy's, the API's).

Checked by: `OddsApiClientTest`

#### Scenario: Odds for the Premier League
- **WHEN** the app asks for `/sports/soccer_epl/odds` with the markets h2h and the key "secret"
- **THEN** the address's query is `markets=h2h`, and the request has the header `x-api-key: secret`

### Requirement: Quota
The credits left SHALL be Steward's, which reads every answer's credit headers (credits left, used and the call's
cost) and catches up through the free sports call; an answer without credit numbers SHALL count as zero. An
out-of-credits answer (0 left in its headers) SHALL stop every odds call; a refused answer without credit numbers (a
bad key) SHALL NOT block the month.

Checked by: `OddsCacheServiceTest` (Steward's count), `OddsApiAllowanceTest`

#### Scenario: No header
- **WHEN** an answer has no credits header
- **THEN** its cost is recorded as 0

#### Scenario: Steward's count
- **WHEN** Steward has 300 credits left and an answer says 999
- **THEN** the odds parts say 300 left

#### Scenario: Out of credits
- **WHEN** The Odds API refuses a call with `x-requests-remaining: 0` and `x-requests-used: 500`
- **THEN** 0 credits are left and no more odds calls are sent, bet windows included

#### Scenario: Bad key
- **WHEN** a call is refused with no credit headers (an invalid key)
- **THEN** nothing is blocked: with the key fixed, the next call goes

### Requirement: Where from and what it cost
Odds answers SHALL say where the odds come from (`meta.source`), when they were fetched (`meta.asOf`), and, for anything that can spend credits, what it spent, the credits left as last said and when they reset (`meta.usage`); extra markets that stopped early SHALL say why in `meta.warnings`.

Checked by: `OddsCacheControllerTest`, `FootballControllerTest`

#### Scenario: Credits left
- **WHEN** The Odds API says 481 credits left and 19 used
- **THEN** `/api/odds/cache/quota` answers `{"data": {"remaining": "481", "used": "19", "ok": true}, "meta": {"source": "The Odds API", "usage": {"spent": 0, "left": 481, "resetsAt": "<the 1st of next month>T00:00:00Z"}}}`

### Requirement: Our own odds model
Prices SHALL be held, saved and served as the app's own records (`Match`, `Bookmaker`, `Market`, `Price`), with ISO-8601 UTC kick-offs and decimal odds above 1, fetched through an `OddsProvider`. The Odds API's field names SHALL appear only in `vendor/theoddsapi`, and the page scripts SHALL read our names.

Checked by: `VendorBoundaryTest`, `OddsRecordsTest`, `TheOddsApiOddsTest`, `FootballControllerTest`

#### Scenario: A price from The Odds API
- **WHEN** The Odds API lists Arsenal v Chelsea (`commence_time` 2026-11-21T15:00:00Z) with Sky Bet's Arsenal price 1.8
- **THEN** the app holds `Match(e1, soccer_epl, EPL, 2026-11-21T15:00:00Z, Arsenal, Chelsea)` with Sky Bet's `h2h` market and `Price(Arsenal, 1.8)`, and `/api/football/games/soccer_epl` answers `kickoffAt`, `homeName`, `gameId` and `prices`

#### Scenario: Not a price
- **WHEN** an answer has a suspended price of 1.0
- **THEN** it's left out

#### Scenario: Vendor names stay in the adapter
- **WHEN** a service or a page script reads `commence_time`
- **THEN** `VendorBoundaryTest` fails naming the file

### Requirement: Capabilities reported
`GET /api/capabilities` SHALL say which capabilities have a provider and whether it's ready (its key saved), without calling it.

Checked by: `CapabilitiesControllerTest`

#### Scenario: Odds available
- **WHEN** The Odds API's key is saved
- **THEN** `/api/capabilities` answers `[{"capability":"odds","provider":"The Odds API","ready":true}]`

### Requirement: Credits from Steward
The odds parts SHALL read the credits left from Steward's balance for The Odds API, with no count of their own.

Checked by: `OddsCacheServiceTest`

#### Scenario: Balance
- **WHEN** Steward's balance for odds-api has 300 remaining
- **THEN** Settings and the odds parts say 300 credits left

### Requirement: Odds calls are Steward endpoints
Every call to The Odds API SHALL go through `OddsEndpoints`, priced by the markets it asks for (1 credit each), with the
sports and events lists free. Steward SHALL save each response with the fetch and log it; a save that fails SHALL log
nothing. What's fetched and saved SHALL be as before, and nothing else SHALL call The Odds API (only its allowance's free
balance check).

Checked by: `OddsCacheServiceTest`, `OddsEndpointsTest`, `OddsSavingTest`, `ThroughStewardTest`

#### Scenario: Match odds
- **WHEN** Refresh Odds fetches the Premier League's match result and goals line from skybet for 30 days
- **THEN** Steward plans 1 call costing 2 credits, the prices are saved as before, and Steward's fetch log has the call

#### Scenario: Free lists
- **WHEN** the sports in season are read
- **THEN** Steward plans a call costing 0 credits

### Requirement: Refresh Odds runs the server's list
Refresh Odds SHALL fetch from the saved choices (bookmaker, match result, Favourites or All, ticked markets): the
match result for each competition with games, then one call per match in scope with every ticked, offered market,
soonest kick-off first. The page SHALL send only the choice picked: All, or What Fits' count.

Checked by: `OddsPlanTest`, `football-page.test.js`

#### Scenario: What Fits
- **WHEN** Favourites' matches is picked with Both Teams to Score ticked, 3 favourites' matches are listed (Sat, Sun,
  Tue) and the person picks What Fits for 2
- **THEN** the server fetches Saturday's and Sunday's, 2 credits, and the page sent no match ids

### Requirement: Odds without a key
The Odds API key SHALL be optional: the app SHALL be set up with only the GOAL API key, and with no Odds key it SHALL
make no Odds API calls, keep saved odds, and show its odds buttons and Settings odds tiles off with "Add a key for The
Odds API in Settings to get odds".

Checked by: `SettingsServiceTest`, `TheOddsApiOddsTest`, `football-page.test.js`, `settings-page.test.js`

#### Scenario: GOAL key only
- **WHEN** storage is chosen and only the GOAL API key is saved
- **THEN** the app counts as set up, Refresh Odds is off with that line, and The Odds API gets no request

#### Scenario: Key added later
- **WHEN** an Odds key is then saved in Settings
- **THEN** Refresh Odds is on, with no restart

### Requirement: Refresh Odds priced from calls lists
The Refresh Odds pop-up SHALL get Match Result's and Extra Markets' costs from Steward pricing their calls lists, not
from totals the page adds up.

Checked by: `football-page.test.js`

#### Scenario: Match result
- **WHEN** 6 competitions have games and the match result is 2 credits a competition
- **THEN** the Match Result box reads "12 credits", and the page sent no units

### Requirement: Extra markets for games not matched yet
Steward's extra-markets list SHALL also count favourites' upcoming games in a competition with odds that aren't matched
to an Odds API event yet, each at its markets' price and as "up to", so a Refresh Odds that fetches the match result
first also fetches their extra markets.

Checked by: `OddsPlanTest`

#### Scenario: Nothing matched yet
- **WHEN** Arsenal (a favourite) v Spurs is in 10 days with no Odds API event, and BTTS and Alternate Totals are ticked
- **THEN** the list has "Arsenal v Spurs · …" at 2 credits, and Settings reads "up to" for the extra markets

### Requirement: Extra markets and bet windows are separate calls
A match's extra markets and its bet-window odds SHALL be separate Odds API endpoints, each saved where it is today (the
match's prices; the window's prices), with the window part of a bet-window call, so Steward lists and logs them apart.

Checked by: `OddsSavingTest`, `OddsCacheServiceTest`

#### Scenario: Two calls for one match
- **WHEN** Arsenal v Spurs has its scorer markets fetched in Refresh Odds, then its HT bet window's match result
- **THEN** Steward's fetch log has one extra-markets call and one bet-window call for `HT`, and the HT prices are saved
  apart from the pre-match ones

### Requirement: The free match list every 30 minutes
The free list of upcoming matches SHALL be due once it's 30 minutes old, by Steward's fetch log, so a restart doesn't
list them again early; a refresh that forces it SHALL fetch it whatever its age. A competition that couldn't be listed
(refused, or out of season) SHALL be tried again next time.

Checked by: `OddsSavingTest`, `OddsCacheServiceTest` (the call at 10:31: no test yet)

#### Scenario: After a restart
- **WHEN** the Premier League's matches were listed at 10:00 and the app restarts at 10:10
- **THEN** listing at 10:15 makes no call, and listing at 10:31 makes 1 (free)

### Requirement: A failed or empty odds response keeps what's saved
When The Odds API refuses a call, the saved odds SHALL stay as they were and the call SHALL not be logged as fetched.
When Refresh Odds answers with no matches for a competition, its saved matches that haven't kicked off SHALL stay (the
refresh itself is saved, with no matches).

Checked by: `OddsSavingTest`, `OddsCacheServiceTest`

#### Scenario: Refused
- **WHEN** 12 Premier League matches have prices saved and Refresh Odds is refused with 429
- **THEN** the 12 matches and their prices are still there, and the call isn't in Steward's fetch log

#### Scenario: Empty
- **WHEN** 12 Premier League matches have prices saved and Refresh Odds answers 200 with no matches for it
- **THEN** the 12 matches and their prices are still there (today they'd be removed)
