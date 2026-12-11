package com.example.nickbar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal data class RankingProfile(val name: String?, val username: String?, val avatar: String?) {
    fun saved(): JSONObject = JSONObject().put("displayName", name).put("username", username).put("avatar", avatar)

    companion object {
        fun restore(data: JSONObject): RankingProfile? {
            val oldName = data.label("name")
            val username = data.label("username")?.removeSuffix("#0") ?: oldName?.let(::legacyUsername)
            return create(data.label("displayName") ?: oldName?.takeUnless { legacyUsername(it) != null },
                username, data.label("avatar", 512))
        }

        fun fromUser(user: JSONObject): RankingProfile? {
            val identities = user.optJSONArray("identities")
            val discord = (0 until (identities?.length() ?: 0))
                .mapNotNull { identities?.optJSONObject(it) }
                .firstOrNull { it.optString("provider") == "discord" }
                ?.optJSONObject("identity_data")
            val metadata = user.optJSONObject("user_metadata")
                ?.takeIf { user.optJSONObject("app_metadata")?.optString("provider") == "discord" }
            val fields = listOfNotNull(discord, metadata)
            val legacyName = fields.firstNotNullOfOrNull { it.label("name") ?: it.label("full_name") }
            val username = fields.firstNotNullOfOrNull {
                it.label("preferred_username") ?: it.label("user_name") ?: it.label("username")
            }?.removeSuffix("#0") ?: legacyName?.let(::legacyUsername)
            val name = fields.firstNotNullOfOrNull { it.label("global_name") }
                ?: legacyName?.takeUnless { legacyUsername(it) != null || it.equals(username, ignoreCase = true) }
            val avatar = fields.firstNotNullOfOrNull {
                discordAvatar(it.label("avatar_url", 512)) ?: discordAvatar(it.label("picture", 512))
            }
            return create(name, username, avatar)
        }

        fun fromDiscord(user: JSONObject, fallbackAvatar: String?): RankingProfile? {
            val username = user.label("username") ?: return null
            val id = user.label("id")?.takeIf { it.matches(Regex("[0-9]{16,21}")) }
            val avatarHash = user.label("avatar")?.takeIf { it.matches(Regex("(a_)?[0-9a-f]{32}")) }
            val avatar = if (id != null && avatarHash != null) {
                Uri.parse("https://cdn.discordapp.com").buildUpon()
                    .appendPath("avatars").appendPath(id).appendPath("$avatarHash.png")
                    .appendQueryParameter("size", "128").build().toString()
            } else fallbackAvatar
            return create(user.label("global_name"), username, avatar)
        }

        private fun legacyUsername(value: String): String? =
            value.takeIf { it.matches(Regex("[a-z0-9_.]{2,32}#0")) }?.removeSuffix("#0")

        private fun create(name: String?, username: String?, avatar: String?): RankingProfile? =
            RankingProfile(name, username, discordAvatar(avatar))
                .takeIf { it.name != null || it.username != null || it.avatar != null }
    }
}

private fun JSONObject.label(key: String, length: Int = 100): String? =
    (opt(key) as? String)?.trim()?.takeIf { it.isNotEmpty() && it.length <= length }

private fun discordAvatar(value: String?): String? {
    if (value == null) return null
    val uri = try {
        java.net.URI(value)
    } catch (_: java.net.URISyntaxException) {
        return null
    }
    return value.takeIf {
        uri.scheme == "https" && uri.host in setOf("cdn.discordapp.com", "media.discordapp.net") &&
            uri.port in listOf(-1, 443) && uri.userInfo == null &&
            (uri.path?.startsWith("/avatars/") == true || uri.path?.startsWith("/embed/avatars/") == true)
    }
}

internal fun loadRankingAvatar(value: String): Bitmap? {
    val url = discordAvatar(value) ?: return null
    val connection = URL(url).openConnection() as HttpsURLConnection
    return try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        if (connection.responseCode != 200) return null
        val bytes = connection.inputStream.use { it.readLimited(512 * 1024) }
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
        if (options.outWidth !in 1..2048 || options.outHeight !in 1..2048) return null
        options.inSampleSize = Integer.highestOneBit((maxOf(options.outWidth, options.outHeight) / 128).coerceAtLeast(1))
        options.inJustDecodeBounds = false
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    } finally {
        connection.disconnect()
    }
}
