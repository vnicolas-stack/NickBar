package com.example.nickbar

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/** The session player owns the queue. The auxiliary player only plays the overlap. */
@UnstableApi
internal class Crossfade(
    private val context: Context,
    private val player: ExoPlayer,
    private val seconds: (MediaItem, MediaItem) -> Int,
    private val trackEndTimer: () -> Boolean,
    private val enabled: () -> Boolean,
) : Player.Listener {
    private val handler = Handler(Looper.getMainLooper())
    private var incoming: ExoPlayer? = null
    private var from: MediaItem? = null
    private var to: MediaItem? = null
    private var baseVolume = 1f
    private var fading = false
    private var handoff = false
    private var nextIndex = C.INDEX_UNSET
    private var handoffPosition = 0L
    private var handoffStarted = 0L

    private val clock = object : Runnable {
        override fun run() {
            tick()
            if (handoff || player.isPlaying && enabled()) handler.postDelayed(this, if (incoming == null) 180L else 25L)
        }
    }

    init { player.addListener(this) }

    fun restart() {
        cancel()
        schedule()
    }

    private fun schedule() {
        handler.removeCallbacks(clock)
        if (handoff || player.isPlaying && enabled()) handler.post(clock)
    }

    private fun cancel() {
        val other = incoming ?: return
        incoming = null
        from = null
        to = null
        nextIndex = C.INDEX_UNSET
        if (fading || handoff) player.volume = baseVolume
        fading = false
        handoff = false
        PlayerHolder.equalizer.attachOverlap(null)
        other.release()
    }

    private fun tick() {
        val other = incoming
        if (handoff) {
            val elapsed = SystemClock.elapsedRealtime() - handoffStarted
            if (!player.playWhenReady || player.playerError != null || elapsed >= 1500L ||
                (player.isPlaying && player.currentPosition > handoffPosition && elapsed >= 50L)
            ) cancel()
            return
        }
        // Take over before the automatic transition can start the next item at zero.
        if (fading && other != null && other.currentPosition > 0L &&
            player.currentMediaItem == from && player.playWhenReady &&
            player.duration > 0 && player.duration - player.currentPosition <=
            (90 * player.playbackParameters.speed).toLong() &&
            player.nextMediaItemIndex == nextIndex
        ) {
            beginHandoff(other)
            return
        }
        val current = player.currentMediaItem
        val index = player.nextMediaItemIndex
        if (!player.isPlaying || trackEndTimer() || player.repeatMode == Player.REPEAT_MODE_ONE ||
            current == null || index == C.INDEX_UNSET || player.duration <= 0
        ) {
            cancel()
            return
        }
        val next = player.getMediaItemAt(index)
        val duration = seconds(current, next).coerceIn(0, 20) * 1000L
        val speed = player.playbackParameters.speed
        val remaining = (player.duration - player.currentPosition) / speed
        val overlap = minOf(duration.toFloat(), player.duration / speed / 2f,
            (next.mediaMetadata.durationMs ?: Long.MAX_VALUE) / speed / 2f)
        if (overlap <= 0f || remaining <= 0f || remaining > overlap + 1200f ||
            other != null && (from != current || to != next || other.playerError != null)
        ) {
            cancel()
            return
        }
        if (other == null) {
            if (remaining < 250f) return
            baseVolume = player.volume
            from = current
            to = next
            nextIndex = index
            incoming = ExoPlayer.Builder(context).build().also {
                it.setAudioAttributes(player.audioAttributes, false)
                it.volume = 0f
                it.playbackParameters = player.playbackParameters
                PlayerHolder.equalizer.attachOverlap(it)
                it.setMediaItem(next)
                it.prepare()
            }
            return
        }
        if (remaining > overlap || other.playbackState != Player.STATE_READY) return
        if (!other.playWhenReady) other.play()
        if (!other.isPlaying) return

        fading = true
        val fraction = (1f - remaining / overlap).coerceIn(0f, 1f)
        player.volume = baseVolume * (1f - fraction)
        other.volume = baseVolume * fraction
    }

    private fun beginHandoff(other: ExoPlayer) {
        handoff = true
        handoffStarted = SystemClock.elapsedRealtime()
        handoffPosition = other.currentPosition
        player.volume = 0f
        other.volume = baseVolume
        player.seekTo(nextIndex, handoffPosition)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val other = incoming ?: return
        if (handoff && player.currentMediaItemIndex == nextIndex && mediaItem == to) return
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO && player.currentMediaItemIndex == nextIndex &&
            mediaItem == to && fading && other.currentPosition > 0L
        ) {
            beginHandoff(other)
        } else cancel()
        schedule()
    }

    override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
        if (reason == Player.DISCONTINUITY_REASON_SEEK &&
            (!handoff || new.mediaItemIndex != nextIndex || new.positionMs != handoffPosition)
        ) cancel()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (!player.playWhenReady || player.playerError != null ||
            (!handoff && !fading && !player.isPlaying) ||
            player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE ||
            events.containsAny(Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED,
                Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED) ||
            (!handoff && events.contains(Player.EVENT_TIMELINE_CHANGED))
        ) cancel()
        if (events.containsAny(Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_ITEM_TRANSITION,
                Player.EVENT_TIMELINE_CHANGED, Player.EVENT_PLAYBACK_STATE_CHANGED,
                Player.EVENT_PLAYBACK_PARAMETERS_CHANGED, Player.EVENT_REPEAT_MODE_CHANGED)
        ) schedule()
    }
}
