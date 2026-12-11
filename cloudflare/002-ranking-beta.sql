CREATE INDEX IF NOT EXISTS play_events_by_account_time
    ON play_events (account_id, played_at);

CREATE TABLE IF NOT EXISTS ranking_deleted_accounts (
    account_id TEXT PRIMARY KEY NOT NULL
);
