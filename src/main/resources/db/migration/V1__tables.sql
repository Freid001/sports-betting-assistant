-- Sports Betting Assistant's tables (the template makes its own: settings, setting_values, refreshes, api_usage).
--
-- V1 is the schema as it was at the last version before Flyway (BettingSchema's version 10): a new database gets it
-- here; an older database is brought up to version 10 by BettingSchema first, then this finds everything already
-- there (each statement is harmless twice). Changes from now on: a new file, V2__what_changed.sql, V3__..., never
-- an edit to one that has run.

CREATE TABLE IF NOT EXISTS competitions (code TEXT PRIMARY KEY, name TEXT, type TEXT);

CREATE TABLE IF NOT EXISTS teams (id INTEGER PRIMARY KEY, name TEXT NOT NULL, short_name TEXT, tla TEXT,
    crest TEXT, country TEXT);

CREATE TABLE IF NOT EXISTS competition_teams (competition TEXT NOT NULL, team_id INTEGER NOT NULL,
    PRIMARY KEY (competition, team_id));

CREATE TABLE IF NOT EXISTS odds_events (id TEXT PRIMARY KEY, sport TEXT NOT NULL, sport_title TEXT,
    kickoff_at TEXT, home_team TEXT, away_team TEXT);

CREATE TABLE IF NOT EXISTS goal_teams (goal_id TEXT PRIMARY KEY, team_id INTEGER NOT NULL);

CREATE TABLE IF NOT EXISTS games (id INTEGER PRIMARY KEY, competition TEXT NOT NULL, kickoff_at TEXT NOT NULL,
    home_team_id INTEGER NOT NULL REFERENCES teams (id), away_team_id INTEGER NOT NULL REFERENCES teams (id),
    status TEXT, stage TEXT, grp TEXT, matchday INTEGER, home_goals INTEGER, away_goals INTEGER,
    ht_home INTEGER, ht_away INTEGER);

CREATE TABLE IF NOT EXISTS game_sources (source TEXT NOT NULL, source_id TEXT NOT NULL,
    game_id INTEGER NOT NULL REFERENCES games (id), PRIMARY KEY (source, source_id));

CREATE TABLE IF NOT EXISTS team_names (source TEXT NOT NULL, name TEXT NOT NULL,
    team_id INTEGER NOT NULL REFERENCES teams (id), PRIMARY KEY (source, name));

CREATE TABLE IF NOT EXISTS live_follow (game_id INTEGER PRIMARY KEY REFERENCES games (id));

CREATE TABLE IF NOT EXISTS players (id INTEGER PRIMARY KEY, name TEXT NOT NULL, position TEXT, age INTEGER, image TEXT);

CREATE TABLE IF NOT EXISTS player_sources (source TEXT NOT NULL, source_id TEXT NOT NULL,
    player_id INTEGER NOT NULL REFERENCES players (id), PRIMARY KEY (source, source_id));

CREATE TABLE IF NOT EXISTS team_players (team_id INTEGER NOT NULL REFERENCES teams (id),
    player_id INTEGER NOT NULL REFERENCES players (id), shirt INTEGER, captain INTEGER, injured INTEGER,
    filed_under TEXT, looked_up INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (team_id, player_id));

CREATE TABLE IF NOT EXISTS player_season_stats (player_id INTEGER NOT NULL REFERENCES players (id),
    team_id INTEGER NOT NULL REFERENCES teams (id), stat TEXT NOT NULL, value REAL NOT NULL,
    PRIMARY KEY (player_id, team_id, stat));

CREATE TABLE IF NOT EXISTS scorers (competition TEXT NOT NULL, player_id INTEGER NOT NULL REFERENCES players (id),
    team_id INTEGER REFERENCES teams (id), goals INTEGER, assists INTEGER, penalties INTEGER, games INTEGER,
    PRIMARY KEY (competition, player_id));

CREATE TABLE IF NOT EXISTS live_state (game_id INTEGER PRIMARY KEY REFERENCES games (id), league_id TEXT, status TEXT,
    live INTEGER NOT NULL DEFAULT 0, minute TEXT, elapsed INTEGER, extra INTEGER, period TEXT,
    home_score INTEGER, away_score INTEGER, ht_home INTEGER, ht_away INTEGER, updated_at TEXT, ticked INTEGER);

CREATE TABLE IF NOT EXISTS live_points (game_id INTEGER NOT NULL REFERENCES games (id), point TEXT NOT NULL, minute TEXT,
    home_score INTEGER, away_score INTEGER, xg_home REAL, xg_away REAL, final INTEGER, saved_at TEXT,
    PRIMARY KEY (game_id, point));

CREATE TABLE IF NOT EXISTS live_point_stats (game_id INTEGER NOT NULL REFERENCES games (id), point TEXT NOT NULL,
    position INTEGER NOT NULL, stat TEXT NOT NULL, home REAL, away REAL, unit TEXT,
    PRIMARY KEY (game_id, point, position));

CREATE TABLE IF NOT EXISTS live_shooters (game_id INTEGER NOT NULL REFERENCES games (id), side TEXT NOT NULL,
    position INTEGER NOT NULL, name TEXT, shots INTEGER, on_target INTEGER, goals INTEGER,
    PRIMARY KEY (game_id, side, position));

CREATE TABLE IF NOT EXISTS live_events (game_id INTEGER NOT NULL REFERENCES games (id), seq INTEGER NOT NULL,
    kind TEXT NOT NULL, side TEXT, player TEXT, assist TEXT, info TEXT, score TEXT, minute TEXT, half INTEGER,
    elapsed INTEGER, sort_order INTEGER, source TEXT, seen_at TEXT, PRIMARY KEY (game_id, seq));

CREATE TABLE IF NOT EXISTS game_videos (game_id INTEGER PRIMARY KEY REFERENCES games (id), url TEXT, title TEXT,
    checked_at TEXT);

CREATE TABLE IF NOT EXISTS odds_fetch_markets (sport TEXT NOT NULL REFERENCES odds_fetches (sport), market TEXT NOT NULL,
    PRIMARY KEY (sport, market));

CREATE TABLE IF NOT EXISTS odds_fetch_bookmakers (sport TEXT NOT NULL REFERENCES odds_fetches (sport), bookmaker TEXT NOT NULL,
    PRIMARY KEY (sport, bookmaker));

CREATE TABLE IF NOT EXISTS "odds_fetches" (sport TEXT PRIMARY KEY, fetched_at TEXT NOT NULL, days INTEGER, credits INTEGER);

CREATE TABLE IF NOT EXISTS odds_extra_fetch_markets (event_id TEXT NOT NULL, bookmaker TEXT NOT NULL, market TEXT NOT NULL,
    PRIMARY KEY (event_id, bookmaker, market));

CREATE TABLE IF NOT EXISTS "odds_extra_fetches" (event_id TEXT NOT NULL, bookmaker TEXT NOT NULL, fetched_at TEXT NOT NULL,
    credits INTEGER, PRIMARY KEY (event_id, bookmaker));

CREATE TABLE IF NOT EXISTS odds_live_prices (event_id TEXT NOT NULL, bookmaker TEXT NOT NULL, point TEXT NOT NULL,
    position INTEGER NOT NULL, market TEXT NOT NULL, outcome TEXT, description TEXT, line REAL, price REAL,
    PRIMARY KEY (event_id, bookmaker, point, position));

CREATE TABLE IF NOT EXISTS "odds_live_points" (event_id TEXT NOT NULL, bookmaker TEXT NOT NULL, point TEXT NOT NULL,
    fetched_at TEXT, credits INTEGER, PRIMARY KEY (event_id, bookmaker, point));

CREATE TABLE IF NOT EXISTS "predictions" (game_id INTEGER NOT NULL REFERENCES games (id), point TEXT NOT NULL,
    saved_at TEXT, model_version TEXT, confidence TEXT, minute INTEGER, home_goals INTEGER, away_goals INTEGER,
    has_bets INTEGER NOT NULL DEFAULT 0, PRIMARY KEY (game_id, point));

CREATE TABLE IF NOT EXISTS prediction_numbers (game_id INTEGER NOT NULL, point TEXT NOT NULL, kind TEXT NOT NULL,
    name TEXT NOT NULL, value REAL NOT NULL, PRIMARY KEY (game_id, point, kind, name),
    FOREIGN KEY (game_id, point) REFERENCES predictions (game_id, point));

CREATE TABLE IF NOT EXISTS prediction_lines (game_id INTEGER NOT NULL, point TEXT NOT NULL, line_no INTEGER NOT NULL,
    label TEXT, text TEXT, PRIMARY KEY (game_id, point, line_no),
    FOREIGN KEY (game_id, point) REFERENCES predictions (game_id, point));

CREATE TABLE IF NOT EXISTS prediction_bets (game_id INTEGER NOT NULL, point TEXT NOT NULL, rank INTEGER NOT NULL,
    market TEXT, label TEXT, price REAL, chance REAL, fits INTEGER, hint TEXT, ours REAL, fair REAL, ret REAL,
    verdict TEXT, verdict_class TEXT, PRIMARY KEY (game_id, point, rank),
    FOREIGN KEY (game_id, point) REFERENCES predictions (game_id, point));

CREATE TABLE IF NOT EXISTS head_to_head (game_id INTEGER PRIMARY KEY REFERENCES games (id), number_of_matches INTEGER,
    total_goals INTEGER, fetched_at TEXT NOT NULL);

CREATE TABLE IF NOT EXISTS head_to_head_games (game_id INTEGER NOT NULL REFERENCES games (id), position INTEGER NOT NULL,
    played_at TEXT, competition_name TEXT, home_team_id INTEGER REFERENCES teams (id),
    away_team_id INTEGER REFERENCES teams (id), home_goals INTEGER, away_goals INTEGER,
    PRIMARY KEY (game_id, position));

CREATE TABLE IF NOT EXISTS "standings" (competition TEXT NOT NULL, team_id INTEGER NOT NULL REFERENCES teams (id),
    position INTEGER, played INTEGER, won INTEGER, draw INTEGER, lost INTEGER, goals_for INTEGER,
    goals_against INTEGER, points INTEGER, grp TEXT, PRIMARY KEY (competition, team_id));

CREATE TABLE IF NOT EXISTS "favourites" (position INTEGER PRIMARY KEY, team_id INTEGER UNIQUE REFERENCES teams (id),
    name TEXT UNIQUE, type TEXT, CHECK (team_id IS NOT NULL OR name IS NOT NULL));

CREATE TABLE IF NOT EXISTS bookmakers (key TEXT PRIMARY KEY, title TEXT);

CREATE TABLE IF NOT EXISTS "odds_prices" (event_id TEXT NOT NULL, position INTEGER NOT NULL,
    bookmaker TEXT REFERENCES bookmakers (key), market TEXT, outcome TEXT, description TEXT, line REAL,
    price REAL, updated_at TEXT, PRIMARY KEY (event_id, position));

CREATE TABLE IF NOT EXISTS live_commentary (game_id INTEGER NOT NULL REFERENCES games (id), seq INTEGER NOT NULL,
    clock TEXT, half INTEGER, minute TEXT, sort_order INTEGER, side TEXT, player TEXT, kind TEXT, text TEXT,
    PRIMARY KEY (game_id, seq));

CREATE TABLE IF NOT EXISTS live_commentary_reads (game_id INTEGER PRIMARY KEY REFERENCES games (id), read_at TEXT NOT NULL);

CREATE TABLE IF NOT EXISTS game_lineups (game_id INTEGER NOT NULL REFERENCES games (id), seq INTEGER NOT NULL,
    side TEXT NOT NULL, role TEXT NOT NULL, name TEXT NOT NULL, number TEXT, position TEXT,
    PRIMARY KEY (game_id, seq));

CREATE TABLE IF NOT EXISTS game_lineup_reads (game_id INTEGER PRIMARY KEY REFERENCES games (id), checked_at TEXT NOT NULL);

CREATE INDEX IF NOT EXISTS odds_events_by_sport ON odds_events (sport, kickoff_at);

CREATE INDEX IF NOT EXISTS goal_teams_by_team ON goal_teams (team_id);

CREATE INDEX IF NOT EXISTS games_by_home ON games (home_team_id, kickoff_at);

CREATE INDEX IF NOT EXISTS games_by_away ON games (away_team_id, kickoff_at);

CREATE INDEX IF NOT EXISTS games_by_competition ON games (competition, status);

CREATE INDEX IF NOT EXISTS game_sources_by_game ON game_sources (game_id, source);

CREATE INDEX IF NOT EXISTS player_sources_by_player ON player_sources (player_id, source);

CREATE INDEX IF NOT EXISTS team_players_by_player ON team_players (player_id);
