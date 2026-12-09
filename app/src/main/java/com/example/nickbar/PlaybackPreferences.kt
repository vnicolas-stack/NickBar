package com.example.nickbar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.json.JSONArray

internal data class QueueSnapshot(
    val ids: List<Long>,
    val originalIds: List<Long>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeat: Int,
)

@UnstableApi
internal class PlaybackPreferences(context: Context, private val player: ExoPlayer) : Player.Listener {
    private val prefs = context.getSharedPreferences("nickbar_resume", Context.MODE_PRIVATE)
    private val handler = Handler(Looper.getMainLooper())
    private var savedOrder: List<Track>? = null
    private var savedIds: List<Long>? = null
    val timerMinutes = mutableIntStateOf(prefs.getInt("timer_minutes", 30).coerceIn(1, 180))
    val timerDeadline = mutableLongStateOf(0L)
    val timerUntilTrackEnd = mutableStateOf(false)
    val replayGainMode = mutableStateOf(
        ReplayGainMode.entries.firstOrNull { it.name == prefs.getString("gain_mode", null) } ?: ReplayGainMode.OFF,
    )

    val crossfadeEnabled = mutableStateOf(prefs.getBoolean("crossfade_enabled", false))
    val crossfadeSeconds = mutableIntStateOf(prefs.getInt("crossfade_seconds", 5).coerceIn(0, 20))
    private var mixPlaylistId: String? = null
    private val crossfade = Crossfade(context.applicationContext, player, { from, to ->
        val overrides = mixPlaylistId?.let { id -> prefs.getInt(mixKey(id, from.mediaId, to.mediaId), -1) } ?: -1
        if (overrides >= 0) overrides else if (crossfadeEnabled.value) crossfadeSeconds.intValue else 0
    }, { timerUntilTrackEnd.value }, {
        mixPlaylistId != null || crossfadeEnabled.value && crossfadeSeconds.intValue > 0
    })

    private fun mixKey(id: String, from: String, to: String) = "mix/$id/$from/$to"

    fun playlistTransition(id: String, from: Long, to: Long): Int =
        prefs.getInt(mixKey(id, from.toString(), to.toString()), -1)

    fun setPlaylistTransition(id: String, from: Long, to: Long, seconds: Int) {
        val key = mixKey(id, from.toString(), to.toString())
        val edit = prefs.edit()
        if (seconds < 0) edit.remove(key) else edit.putInt(key, seconds.coerceIn(0, 20))
        edit.apply()
        crossfade.restart()
    }

    fun usePlaylistMix(id: String?) {
        if (mixPlaylistId == id) return
        mixPlaylistId = id
        crossfade.restart()
    }

    fun setCrossfade(enabled: Boolean, seconds: Int) {
        crossfadeEnabled.value = enabled
        crossfadeSeconds.intValue = seconds.coerceIn(0, 20)
        prefs.edit().putBoolean("crossfade_enabled", enabled)
            .putInt("crossfade_seconds", crossfadeSeconds.intValue).apply()
        crossfade.restart()
    }

    private val checkpoint = object : Runnable {
        override fun run() {
            save()
            if (player.isPlaying) handler.postDelayed(this, 10_000L)
        }
    }
    private val sleep = Runnable {
        timerDeadline.longValue = 0L
        player.pause()
    }

    init {
        player.addListener(this)
    }

    fun restore(): QueueSnapshot? = runCatching {
        fun ids(key: String): List<Long> {
            val array = JSONArray(prefs.getString(key, "[]") ?: "[]")
            return List(array.length(), array::getLong)
        }
        val queue = ids("queue")
        if (queue.isEmpty()) return@runCatching null
        QueueSnapshot(
            queue, ids("original"), prefs.getInt("index", 0), prefs.getLong("position", 0L),
            prefs.getBoolean("shuffle", false), prefs.getInt("repeat", Player.REPEAT_MODE_OFF),
        )
    }.getOrNull()

    fun save(queueChanged: Boolean = false) {
        if (player.mediaItemCount == 0 && savedIds == null) return
        val edit = prefs.edit()
        if (queueChanged || savedIds == null) {
            val ids = (0 until player.mediaItemCount).mapNotNull { player.getMediaItemAt(it).mediaId.toLongOrNull() }
            if (ids != savedIds) {
                edit.putString("queue", JSONArray(ids).toString())
                savedIds = ids
            }
        }
        val order = PlayerHolder.originalOrder
        if (order !== savedOrder) {
            edit.putString("original", JSONArray(order.map(Track::id)).toString())
            savedOrder = order
        }
        edit.putInt("index", player.currentMediaItemIndex)
            .putLong("position", player.currentPosition)
            .putBoolean("shuffle", PlayerHolder.shuffleOn)
            .putInt("repeat", player.repeatMode)
            .apply()
    }

    fun setTimer(minutes: Int, enabled: Boolean, untilTrackEnd: Boolean = false) {
        timerMinutes.intValue = minutes.coerceIn(1, 180)
        prefs.edit().putInt("timer_minutes", timerMinutes.intValue).apply()
        handler.removeCallbacks(sleep)
        val delay = timerMinutes.intValue * 60_000L
        timerUntilTrackEnd.value = enabled && untilTrackEnd
        player.setPauseAtEndOfMediaItems(timerUntilTrackEnd.value)
        crossfade.restart()
        timerDeadline.longValue = if (enabled && !untilTrackEnd) SystemClock.elapsedRealtime() + delay else 0L
        if (timerDeadline.longValue > 0) handler.postDelayed(sleep, delay)
    }

    fun enforceTimer() {
        val deadline = timerDeadline.longValue
        if (deadline > 0 && SystemClock.elapsedRealtime() >= deadline) {
            handler.removeCallbacks(sleep)
            sleep.run()
        }
    }

    fun setReplayGain(mode: ReplayGainMode) {
        replayGainMode.value = mode
        prefs.edit().putString("gain_mode", mode.name).apply()
        updateGain()
    }

    private fun updateGain() {
        PlayerHolder.spectrum.playbackGain = replayGainFor(player.currentTracks, replayGainMode.value)
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (timerUntilTrackEnd.value && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
            setTimer(timerMinutes.intValue, enabled = false)
        }
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.containsAny(Player.EVENT_TIMELINE_CHANGED, Player.EVENT_POSITION_DISCONTINUITY,
                Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_REPEAT_MODE_CHANGED, Player.EVENT_IS_PLAYING_CHANGED)) {
            save(queueChanged = events.contains(Player.EVENT_TIMELINE_CHANGED))
        }
        if (events.contains(Player.EVENT_IS_PLAYING_CHANGED)) {
            handler.removeCallbacks(checkpoint)
            if (player.isPlaying) handler.postDelayed(checkpoint, 10_000L)
        }
        if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION)) updateGain()
        if (timerUntilTrackEnd.value && player.playbackState == Player.STATE_ENDED) {
            setTimer(timerMinutes.intValue, enabled = false)
            player.pause()
        }
        if (player.isPlaying) enforceTimer()
    }
}
