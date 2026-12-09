CREATE TABLE recordings (
    title TEXT NOT NULL,
    artist TEXT NOT NULL,
    album TEXT NOT NULL DEFAULT '',
    title_key TEXT NOT NULL,
    artist_key TEXT NOT NULL,
    album_key TEXT NOT NULL DEFAULT '',
    duration INTEGER NOT NULL CHECK (duration > 0),
    word_sync INTEGER NOT NULL DEFAULT 0 CHECK (word_sync IN (0, 1)),
    lyricsfile TEXT NOT NULL DEFAULT '',
    synced_lyrics TEXT NOT NULL DEFAULT '',
    plain_lyrics TEXT NOT NULL DEFAULT '',
    CHECK (length(lyricsfile) + length(synced_lyrics) + length(plain_lyrics) > 0),
    CHECK (word_sync = 0 OR length(lyricsfile) > 0 OR length(synced_lyrics) > 0),
    PRIMARY KEY (title_key, artist_key, album_key, duration)
);
CREATE INDEX recordings_lookup ON recordings (title_key, artist_key, duration);
