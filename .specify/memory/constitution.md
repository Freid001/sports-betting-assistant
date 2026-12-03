# Sports Betting Assistant Constitution

The principles every spec, plan and change is checked against (Spec Kit's "Constitution Check"). The day-to-day
working rules are in `CLAUDE.md`. This app is built on java-local-app-template, whose constitution also applies.

## Core Principles

### I. Read-Only Research Tool (NON-NEGOTIABLE)
The app never signs in to a bookmaker and never places a bet. It informs, and the person decides and bets by hand. Verdicts
are shown as estimates, with a responsible-gambling note.

### II. The Betting Framework Is the Rulebook
The Betting Framework Spec (Claude project *Gambling*) is the source of the betting rules: value means +5% or better
on average; avoided markets (correct score, first goalscorer...) are never recommended; stakes stay within its ranges;
in-play bets fit its time windows. A plan that changes a betting rule must cite the Framework section, or say that the
Framework should change first.

### III. Honest Estimates
The bookmaker's fair chance is the starting point. Our model may only nudge it, within stated caps. A verdict must
never overstate value: thin data softens it, and long shots must not read as big edges. Any change to the model gets
worked examples in its spec, a test, and a decision entry, and its model version goes up.

### IV. Spend Nothing Unseen
Every call to a paid or limited API is shown with its cost before it's spent. Everything fetched is saved and reused.
A failed or empty vendor answer never wipes saved data. Tests never call a real API.

### V. Keys and Data Stay Local
API keys live only in the local database, entered through Settings: never in config, files, logs, traces, tests or
git. `data/`, `*.db` and `*.log` are never committed.

### VI. Our Model, Vendors as Adapters
Pages, services, tables and the API use the app's own records. Each outside source lives in `vendor/<name>` and
translates into them. A missing capability is normal, not breakage.

### VII. Spec, Test, Then Code
Every change starts from its spec in `specs/` (new features: `/speckit-specify` before code). Every requirement has
a test, or is marked as having none yet. Every fix comes with a test that would have caught it.

## Technology Constraints

Java 25, Spring Boot 4, SQLite through the template's Store, Flyway migrations (never edit one that has run), all SQL
in `@Repository` classes, Thymeleaf with the template's JavaScript kit, no npm or front-end build. Official Spring
dependencies only (springdoc is the agreed exception). Laid out by role: `config`, `controller`, `service`,
`repository`, `model`, `vendor/<name>`.

## Development Workflow

Spec → plan → tasks → implement, for anything bigger than a small fix. `.\run test` from `C:\Users\firei\Projects`
must pass. Commit locally as freid001 (noreply) after each change; push only when asked. Decisions go in
`docs/decisions.md`.

## Governance

This constitution overrides other practices. Amending it needs the person's agreement, a decision entry, and a version
bump. Plans that break a principle must say which one and why, in their Complexity Tracking section.

**Version**: 1.0.0 | **Ratified**: 2026-12-03 | **Last Amended**: 2026-12-03
