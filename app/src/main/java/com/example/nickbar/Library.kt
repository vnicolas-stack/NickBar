package com.example.nickbar

/** Um grupo de músicas: um artista, um álbum ou um gênero. */
data class Group(val key: String, val title: String, val subtitle: String, val tracks: List<Track>)

private fun plural(n: Int, one: String, many: String) = if (n == 1) "1 $one" else "$n $many"

fun artistGroups(tracks: List<Track>): List<Group> =
    tracks.groupBy { it.artist }.map { (artist, list) ->
        val albums = list.map { it.album }.distinct().size
        Group(
            key = "artist:$artist",
            title = artist,
            subtitle = "${plural(list.size, ui(R.string.nb_musica), ui(R.string.nb_musicas_count))} · ${plural(albums, ui(R.string.nb_album_count), ui(R.string.nb_albuns_count))}",
            tracks = list,
        )
    }.sortedBy { fold(it.title) }

fun albumGroups(tracks: List<Track>): List<Group> =
    tracks.groupBy { it.album to it.artist }.map { (k, list) ->
        Group(
            key = "album:${k.first}|${k.second}",
            title = k.first,
            subtitle = "${k.second} · ${plural(list.size, ui(R.string.nb_musica), ui(R.string.nb_musicas_count))}",
            tracks = list.sortedBy { it.trackNumber },
        )
    }.sortedBy { fold(it.title) }

fun genreGroups(tracks: List<Track>): List<Group> =
    tracks.groupBy { it.genre }.map { (genre, list) ->
        Group(
            key = "genre:$genre",
            title = genre,
            subtitle = plural(list.size, ui(R.string.nb_musica), ui(R.string.nb_musicas_count)),
            tracks = list,
        )
    }.sortedBy { fold(it.title) }

/** Filtra grupos pelo nome (ignora maiúsculas e acentos). */
fun filterGroups(groups: List<Group>, query: String): List<Group> {
    val q = fold(query.trim())
    return if (q.isEmpty()) groups else groups.filter { fold(it.title).contains(q) }
}
