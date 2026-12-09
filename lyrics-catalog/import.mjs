import { readFileSync, writeFileSync } from "node:fs";
import { normalize } from "./normalize.mjs";

const source = process.argv[2];
if (!source) throw new Error("Uso: node import.mjs faixas.json [faixas.sql]");
const records = JSON.parse(readFileSync(source, "utf8"));
if (!Array.isArray(records) || records.length === 0) throw new Error("Informe um array de faixas.");
const quote = value => "'" + value.replaceAll("'", "''") + "'";
const columns = [
    "title", "artist", "album", "title_key", "artist_key", "album_key", "duration",
    "word_sync", "lyricsfile", "synced_lyrics", "plain_lyrics",
];
const statements = records.map((record, index) => {
    const fail = message => { throw new Error(`Faixa ${index + 1}: ${message}`); };
    const field = (key, limit) => {
        const value = record[key] ?? "";
        if (typeof value !== "string" || value.includes("\0") || Buffer.byteLength(value) > limit) fail(key);
        return value.trim();
    };
    const title = field("title", 300);
    const artist = field("artist", 300);
    const album = field("album", 300);
    const lyricsfile = field("lyricsfile", 50_000);
    const synced = field("syncedLyrics", 50_000);
    const plain = field("plainLyrics", 50_000);
    const { duration } = record;
    if (!title || !artist || !Number.isSafeInteger(duration) || duration <= 0) fail("título, artista e duração em segundos são obrigatórios");
    if (!lyricsfile && !synced && !plain) fail("adicione pelo menos um formato de letra");
    const wordSync = record.hasWordSync === true;
    if (wordSync && !lyricsfile && !synced) fail("informe a letra sincronizada por palavra");
    const values = [title, artist, album, normalize(title), normalize(artist), normalize(album),
        duration, Number(wordSync), lyricsfile, synced, plain];
    return `INSERT INTO recordings (${columns.join(", ")})
VALUES (${values.map(value => typeof value === "number" ? value : quote(value)).join(", ")})
ON CONFLICT(title_key, artist_key, album_key, duration) DO UPDATE SET
    title=excluded.title, artist=excluded.artist, album=excluded.album,
    word_sync=excluded.word_sync, lyricsfile=excluded.lyricsfile,
    synced_lyrics=excluded.synced_lyrics, plain_lyrics=excluded.plain_lyrics;`;
});
const output = statements.join("\n") + "\n";
const destination = process.argv[3];
if (destination) writeFileSync(destination, output, "utf8");
else process.stdout.write(output);
