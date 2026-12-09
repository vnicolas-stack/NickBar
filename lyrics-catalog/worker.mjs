import { normalize } from "./normalize.mjs";

const LOOKUP = `
    SELECT title, artist, album, duration, word_sync, lyricsfile, synced_lyrics, plain_lyrics
    FROM recordings
    WHERE title_key = ?1 AND artist_key = ?2
      AND duration BETWEEN ?3 - 2 AND ?3 + 2
      AND (?4 = '' OR album_key = '' OR album_key = ?4)
    ORDER BY CASE WHEN album_key = ?4 AND ?4 <> '' THEN 0 ELSE 1 END,
             abs(duration - ?3),
             word_sync DESC,
             (synced_lyrics <> '') DESC,
             album_key, duration
    LIMIT 1
`;

export default {
    async fetch(request, { LYRICS }) {
        const url = new URL(request.url);
        if (url.pathname !== "/api/get") return Response.json({ error: "not_found" }, { status: 404 });
        if (request.method !== "GET") {
            return Response.json({ error: "method_not_allowed" }, { status: 405, headers: { Allow: "GET" } });
        }
        const title = url.searchParams.get("track_name") ?? "";
        const artist = url.searchParams.get("artist_name") ?? "";
        const album = url.searchParams.get("album_name") ?? "";
        const duration = Number(url.searchParams.get("duration"));
        if ([title, artist, album].some(field => field.length > 300) ||
            !normalize(title) || !normalize(artist) || !Number.isSafeInteger(duration) || duration <= 0) {
            return Response.json({ error: "invalid_track" }, { status: 400 });
        }

        try {
            const row = await LYRICS.prepare(LOOKUP).bind(
                normalize(title), normalize(artist), duration, normalize(album),
            ).first();
            if (!row) return Response.json({ error: "lyrics_not_found" }, { status: 404 });
            return Response.json({
                trackName: row.title,
                artistName: row.artist,
                albumName: row.album,
                duration: row.duration,
                instrumental: false,
                hasWordSync: Boolean(row.word_sync),
                lyricsfile: row.lyricsfile,
                syncedLyrics: row.synced_lyrics || null,
                plainLyrics: row.plain_lyrics || null,
            });
        } catch (error) {
            console.error("D1 lookup failed", error);
            return Response.json({ error: "catalog_unavailable" }, { status: 503 });
        }
    },
};
