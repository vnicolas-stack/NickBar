CREATE TABLE IF NOT EXISTS play_events (
    event_id TEXT PRIMARY KEY NOT NULL,
    account_id TEXT NOT NULL,
    track_key TEXT NOT NULL,
    title TEXT NOT NULL,
    artist TEXT NOT NULL,
    played_at INTEGER NOT NULL CHECK (played_at > 0)
);

CREATE INDEX IF NOT EXISTS play_events_by_time
    ON play_events (played_at);

CREATE INDEX IF NOT EXISTS play_events_by_account
    ON play_events (account_id);
