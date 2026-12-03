# The app's settings

[← Specs](README.md) · The template's Settings are in its own specs.

**For:** the betting app's own choices, in the template's Settings and Setup pages.

| Id | Requirement | Checked by |
|---|---|---|
| SG-1 | General adds Stake Bar, Animations and Sounds rows (`AppSetting`s and slots in `BettingUi`). | settings-page.test.js |
| SG-2 | Two API keys, The Odds API and GOAL API (`BettingApis`), each tried before it's saved, with its ⓘ pop-up (uses, plans, where to get a key). | SettingsServiceTest |
| SG-3 | An **APIs card** shows each API's usage, and the odds options: bookmaker, extra markets, and which live-odds markets each bet window fetches. | settings-page.test.js, OddsCacheServiceTest |
| SG-4 | Clear Data keeps favourites. The Clear / Reset / Delete pop-ups say what the app's data is. | settings-page.test.js |
| SG-5 | Config in `application.yaml` (records in `config/`): tournaments, leagues, league scorers, live refresh minutes, max games, reserve calls, GOAL API league ids. | PropertiesTest |
| SG-6 | The app is `sportsbetting.localhost:8517`, logging to `~/.freid001/sports-betting-assistant/app.log`. | by hand |
