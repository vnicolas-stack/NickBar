package com.example.nickbar

import android.app.Activity
import android.os.SystemClock
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Rich presence do Discord ("Ouvindo NickBar").
 * Só funciona se o SDK estiver em app/libs/discord_partner_sdk.aar e o APPLICATION_ID abaixo
 * estiver preenchido. Sem isso, tudo aqui vira "não faz nada" e o app roda normal.
 */
object DiscordPresence {

    /** >>> Cole aqui o Application ID da tua aplicação "NickBar" no portal do Discord. <<< */
    const val APPLICATION_ID = 1575477229939458138L

    private const val TAG = "DiscordPresence"
    private const val UPDATE_PENDING = -1L
    private const val UPDATE_TIMEOUT_MS = 15_000L
    private const val INITIAL_RETRY_DELAY_MS = 2_000L
    private const val MAX_RETRY_DELAY_MS = 60_000L

    // todas as chamadas nativas rodam nesta única thread
    private val exec = Executors.newSingleThreadScheduledExecutor()

    // Acessados apenas pela thread do executor.
    private var confirmed: Snapshot? = null
    private var pending: Snapshot? = null
    private var requestId = 0L
    private var sentAtMs = 0L
    private var retryAtMs = 0L
    private var retryDelayMs = INITIAL_RETRY_DELAY_MS
    private var hasActivity = false
    private var ready = false

    @Volatile private var started = false

    private data class Snapshot(
        val title: String,
        val state: String,
        val start: Long,
        val end: Long,
        val audioInfo: String,
    )

    @Volatile private var latest: Snapshot? = null

    private external fun nativeInit(appId: Long)
    private external fun nativeClear()
    private external fun nativeRunCallbacks()
    private external fun nativeUpdateResult(): Long
    private external fun nativeUpdate(
        id: Long, title: String, state: String, startSec: Long, endSec: Long,
        imageText: String,
    )

    fun init(activity: Activity) {
        if (APPLICATION_ID == 0L || started) return
        try {
            // o SDK precisa conhecer uma Activity (chamado por reflexão pra compilar sem o .aar)
            Class.forName("com.discord.socialsdk.DiscordSocialSdkInit")
                .methods.first { it.name == "setEngineActivity" }
                .invoke(null, activity)
            System.loadLibrary("nickbar_discord")
            started = true
            exec.scheduleWithFixedDelay({
                try {
                    nativeRunCallbacks()
                    syncPresence()
                } catch (t: Throwable) {
                    Log.w(TAG, "Falha ao sincronizar a presença", t)
                }
            }, 300, 250, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            Log.i(TAG, "Discord desligado (SDK ausente ou erro): ${t.message}")
        }
    }

    fun update(
        title: String?,
        artist: String?,
        album: String?,
        positionMs: Long,
        durationMs: Long,
        speed: Float,
        audioInfo: String,
    ) {
        if (!started) return
        if (title.isNullOrBlank()) {
            clear()
            return
        }
        val a = artist?.takeIf { it.isNotBlank() && !it.startsWith("Artista desconhecido") }
        val al = album?.takeIf { it.isNotBlank() && !it.startsWith("Álbum desconhecido") }
        val state = listOfNotNull(a, al).joinToString(": ")
        val now = System.currentTimeMillis()
        val start = (now - (positionMs / speed.toDouble()).toLong()) / 1000
        val end = if (durationMs > 0) {
            (now + ((durationMs - positionMs).coerceAtLeast(0) / speed.toDouble()).toLong()) / 1000
        } else 0L

        latest = Snapshot(title, state, start, end, audioInfo)
    }

    /** Limpa a atividade e invalida atualizações pendentes. */
    fun clear() {
        latest = null
    }

    // sempre chamado na thread "exec"
    private fun syncPresence() {
        val desired = latest
        if (desired == null) {
            if (hasActivity) nativeClear()
            hasActivity = false
            confirmed = null
            pending = null
            return
        }

        val now = SystemClock.elapsedRealtime()
        pending?.let { sent ->
            val result = nativeUpdateResult()
            if (result == UPDATE_PENDING && now - sentAtMs < UPDATE_TIMEOUT_MS) return
            pending = null
            if (result == 0L) {
                confirmed = sent
                retryDelayMs = INITIAL_RETRY_DELAY_MS
                Log.d(TAG, "Presença confirmada pelo SDK")
            } else {
                if (result == UPDATE_PENDING) Log.w(TAG, "Sem resposta ao atualizar a presença")
                confirmed = null
                retryAtMs = now + maxOf(retryDelayMs, result)
                retryDelayMs = (retryDelayMs * 2).coerceAtMost(MAX_RETRY_DELAY_MS)
            }
        }

        if (desired == confirmed || now < retryAtMs) return
        if (!ready) {
            nativeInit(APPLICATION_ID)
            ready = true
        }
        nativeUpdate(++requestId, desired.title, desired.state, desired.start, desired.end, desired.audioInfo)
        pending = desired
        sentAtMs = now
        hasActivity = true
    }
}
