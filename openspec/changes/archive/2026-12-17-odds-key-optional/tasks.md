## 1. Key

- [x] 1.1 `BettingApis.OddsApiKey.required()` false; `SettingsService` ready check uses required keys
- [x] 1.2 `/api/settings` (or the page's settings) says whether odds have a key; pages treat no key like Bookmaker: Off, with the key line

## 2. Pages

- [x] 2.1 `football-page.js`, `match-page.js`, `settings-page.js`: off with "Add a key for The Odds API in Settings to get odds"
- [x] 2.2 Odds usage box: "No key saved: odds are off."; Live Odds and bet window notes say there's no key

## 3. Tests and docs

- [x] 3.1 Java: app set up with GOAL key only; nothing calls The Odds API without a key (FakeServer sees no request)
- [x] 3.2 JS: no-key buttons and Settings tiles
- [x] 3.3 README, `docs/decisions.md`
