package com.example.nickbar

import android.app.Activity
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

    // todas as chamadas nativas rodam nesta única thread
    private val exec = Executors.newSingleThreadScheduledExecutor()

    private var sent: Snapshot? = null

    @Volatile private var started = false
    @Volatile private var ready = false

    private class Snapshot(
        val title: String,
        val state: String,
        val start: Long,
        val end: Long,
        val audioInfo: String,
        val key: String,
    )

    @Volatile private var latest: Snapshot? = null

    private external fun nativeInit(appId: Long)
    private external fun nativeShutdown()
    private external fun nativeRunCallbacks()
    private external fun nativeUpdate(
        title: String, state: String, startSec: Long, endSec: Long,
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
                if (started) {
                    try { nativeRunCallbacks() } catch (t: Throwable) { Log.w(TAG, "callbacks", t) }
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

        val key = "${a.orEmpty()}|${al.orEmpty()}|$title"
        val snap = Snapshot(title, state, start, end, audioInfo, key)
        latest = snap

        send(snap)
    }

    /** Limpa a atividade e invalida atualizações pendentes. */
    fun clear() {
        if (!started) return
        latest = null
        exec.execute { shutdownClient() }
    }

    // sempre chamado na thread "exec"
    private fun shutdownClient() {
        if (!ready) return
        try { nativeShutdown() } catch (t: Throwable) { Log.w(TAG, "shutdown", t) }
        ready = false
        sent = null
    }

    private fun send(s: Snapshot) {
        exec.execute {
            try {
                if (latest !== s) return@execute
                val old = sent
                if (ready && old != null && old.key == s.key && old.state == s.state &&
                    old.audioInfo == s.audioInfo &&
                    old.start == s.start && old.end == s.end) return@execute
                if (!ready) {
                    nativeInit(APPLICATION_ID)
                    ready = true
                }
                nativeUpdate(
                    s.title, s.state, s.start, s.end,
                    s.audioInfo,
                )
                sent = s
                Log.d(TAG, "Presença enviada")
            } catch (t: Throwable) {
                Log.w(TAG, "update", t)
            }
        }
    }
}
