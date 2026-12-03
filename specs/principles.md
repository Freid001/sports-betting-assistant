# Principles: what the app will and won't do

[← Specs](README.md) · Why: B1, B2, B3

These hold for every feature.

| Id | Requirement | Checked by |
|---|---|---|
| PRI-1 | **Read-only.** The app never signs in to a bookmaker and never places a bet. Bets are placed by hand. | review |
| PRI-2 | The app follows the **Betting Framework Spec** (the Claude project *Gambling*). Its value rule: a bet is "value" at +5% or better on average. | value-check.test.js |
| PRI-3 | Verdicts are presented as estimates, and the app shows a responsible-gambling note with a UK helpline. | by hand |
| PRI-4 | **No API call is spent without the user seeing its cost first:** each refresh pop-up shows the plan, calls or credits left, the limit, the reset time, and what this refresh will use. | football-page.test.js |
| PRI-5 | Everything fetched is saved, so pages load without spending calls. | StatsRefreshServiceTest, OddsCacheServiceTest |
| PRI-6 | A failed or empty answer from a vendor never wipes data already saved. | OddsCacheServiceTest (aFailedRefreshKeepsTheOldFile, anEmptyLiveAnswerKeepsTheOddsAlreadySavedForThatPoint) |
| PRI-7 | Tests never call a real API or spend credits: clients are tested against a fake server. | GoalApiClientTest, OddsApiClientTest |
| PRI-8 | API keys come from the template's Settings only (`ApiKey` beans in `BettingApis`), never from config or files. | SettingsServiceTest |
