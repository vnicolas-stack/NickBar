package com.example.nickbar

import android.content.Context
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.media.audiofx.AudioEffect
import android.media.audiofx.Equalizer
import android.media.audiofx.PresetReverb
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.media3.common.AuxEffectInfo
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlin.math.abs
import kotlin.math.ln

internal data class EqBand(val frequency: Int, val millibels: Int)
internal enum class EqPreset(val label: String, vararg val gains: Int) {
    FLAT("Plano", 0, 0, 0, 0, 0),
    BASS("Graves", 6, 4, 0, -2, 0),
    VOCAL("Voz", -3, -1, 3, 4, 1),
    POP("Pop", 1, 3, 4, 1, -1),
    ROCK("Rock", 5, 2, -2, 2, 5),
    TREBLE("Agudos", -2, 0, 0, 3, 6),
}

internal val reverbLabels = listOf("Desativada", "Sala pequena", "Sala média", "Sala grande",
    "Salão médio", "Salão grande", "Placa")

@UnstableApi
@Suppress("DEPRECATION")
internal class NickEqualizer(private val context: Context, private val player: ExoPlayer) : Player.Listener {
    private val prefs = context.getSharedPreferences("nickbar_equalizer", Context.MODE_PRIVATE)
    private var attachedSession = -1
    private var effect: Equalizer? = null
    private var reverb: PresetReverb? = null
    private var secondary: ExoPlayer? = null
    val automaticProfiles = mutableStateOf(prefs.getBoolean("automatic_profiles", false))
    val output = mutableStateOf(AudioOutputRoute.profile(context))
    private var lastRouteCheck = 0L
    private var levels = loadBands()
    val enabled = mutableStateOf(prefs.getBoolean(profileKey("enabled"), prefs.getBoolean("enabled", false)))
    val bands = mutableStateOf<List<EqBand>>(emptyList())
    val limits = mutableStateOf(-1500..1500)
    val reverbIndex = mutableIntStateOf(prefs.getInt(profileKey("reverb"), prefs.getInt("reverb", 0)).coerceIn(reverbLabels.indices))
    val reverbFailed = mutableStateOf(false)

    init {
        player.addListener(this)
        context.getSystemService(AudioManager::class.java)?.registerAudioDeviceCallback(object : AudioDeviceCallback() {
            override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) { refreshOutput(force = true) }
            override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) { refreshOutput(force = true) }
        }, Handler(Looper.getMainLooper()))
        attach(player.audioSessionId)
        applyReverb()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        val session = this.player.audioSessionId
        if (session != attachedSession) attach(session)
        refreshOutput()
    }

    private fun profileKey(key: String): String =
        if (automaticProfiles.value) "${output.value.name}/$key" else key

    private fun loadBands() = prefs.getString(profileKey("bands"), prefs.getString("bands", "")).orEmpty()
        .split(',').mapNotNull { entry ->
            val frequency = entry.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
            val gain = entry.substringAfter(':').toIntOrNull() ?: return@mapNotNull null
            frequency to gain
        }.toMap()

    fun setAutomaticProfiles(enabled: Boolean) {
        if (enabled == automaticProfiles.value) return
        saveBands()
        automaticProfiles.value = enabled
        prefs.edit().putBoolean("automatic_profiles", enabled).apply()
        output.value = AudioOutputRoute.profile(context)
        applyProfile()
    }

    fun refreshOutput(force: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastRouteCheck < 1000L) return
        lastRouteCheck = now
        val route = AudioOutputRoute.profile(context)
        if (route == output.value) return
        if (automaticProfiles.value) saveBands()
        output.value = route
        if (automaticProfiles.value) applyProfile()
    }

    private fun applyProfile() {
        levels = loadBands()
        enabled.value = prefs.getBoolean(profileKey("enabled"), prefs.getBoolean("enabled", false))
        reverbIndex.intValue = prefs.getInt(profileKey("reverb"), prefs.getInt("reverb", 0)).coerceIn(reverbLabels.indices)
        attach(player.audioSessionId)
        applyReverb()
    }

    private fun attach(sessionId: Int) {
        attachedSession = sessionId
        effect?.release()
        effect = null
        bands.value = emptyList()
        if (sessionId <= 0) return
        val eq = runCatching { Equalizer(0, sessionId) }.getOrNull() ?: return
        try {
            val range = eq.bandLevelRange
            limits.value = range[0].toInt()..range[1].toInt()
            bands.value = List(eq.numberOfBands.toInt()) { index ->
                val hz = eq.getCenterFreq(index.toShort()) / 1000
                val gain = (levels[hz] ?: 0).coerceIn(limits.value)
                eq.setBandLevel(index.toShort(), gain.toShort())
                EqBand(hz, gain)
            }
            check(eq.setEnabled(enabled.value) == AudioEffect.SUCCESS)
            effect = eq
        } catch (_: RuntimeException) {
            eq.release()
            bands.value = emptyList()
        }
    }

    fun setEnabled(value: Boolean) {
        val status = runCatching { effect?.setEnabled(value) }.getOrNull()
        if (status != AudioEffect.SUCCESS) return
        enabled.value = value
        prefs.edit().putBoolean(profileKey("enabled"), value).apply()
    }

    fun adjust(index: Int, gain: Int) {
        val band = bands.value.getOrNull(index) ?: return
        val level = gain.coerceIn(limits.value)
        if (band.millibels == level) return
        val eq = effect ?: return
        if (runCatching { eq.setBandLevel(index.toShort(), level.toShort()) }.isFailure) return
        bands.value = bands.value.toMutableList().apply { this[index] = band.copy(millibels = level) }
        levels = levels + (band.frequency to level)
    }

    fun saveBands() {
        prefs.edit().putString(profileKey("bands"), levels.entries.joinToString(",") { "${it.key}:${it.value}" }).apply()
    }

    fun preset(preset: EqPreset) {
        val centers = listOf(60, 230, 910, 3600, 14000)
        for ((index, band) in bands.value.withIndex()) {
            val closest = centers.indices.minBy { abs(ln(band.frequency.coerceAtLeast(1).toDouble() / centers[it])) }
            adjust(index, preset.gains[closest] * 100)
        }
        saveBands()
    }

    fun useReverb(index: Int) {
        reverbIndex.intValue = index.coerceIn(reverbLabels.indices)
        applyReverb()
        prefs.edit().putInt(profileKey("reverb"), reverbIndex.intValue).apply()
    }

    fun attachOverlap(other: ExoPlayer?) {
        secondary = other
        if (other != null) {
            val session = player.audioSessionId
            if (session > 0) other.setAudioSessionId(session)
            other.setAuxEffectInfo(auxInfo())
        }
    }

    private fun auxInfo() = AuxEffectInfo(reverb?.id ?: AuxEffectInfo.NO_AUX_EFFECT_ID, if (reverb == null) 0f else 0.3f)

    private fun applyReverb() {
        val index = reverbIndex.intValue
        reverbFailed.value = false
        if (index == 0) {
            player.setAuxEffectInfo(AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f))
            secondary?.setAuxEffectInfo(AuxEffectInfo(AuxEffectInfo.NO_AUX_EFFECT_ID, 0f))
            reverb?.release()
            reverb = null
            return
        }
        try {
            val room = reverb ?: PresetReverb(0, 0).also { reverb = it }
            room.preset = index.toShort()
            check(room.setEnabled(true) == AudioEffect.SUCCESS)
            player.setAuxEffectInfo(auxInfo())
            secondary?.setAuxEffectInfo(auxInfo())
        } catch (_: RuntimeException) {
            reverb?.release()
            reverb = null
            reverbIndex.intValue = 0
            player.setAuxEffectInfo(auxInfo())
            secondary?.setAuxEffectInfo(auxInfo())
            reverbFailed.value = true
        }
    }
}
