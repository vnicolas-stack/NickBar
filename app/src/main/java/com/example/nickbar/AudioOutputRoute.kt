package com.example.nickbar

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build

internal enum class OutputProfile(val label: Int) {
    SPEAKER(R.string.nb_output_speaker),
    WIRED(R.string.nb_output_wired),
    BLUETOOTH(R.string.nb_output_bluetooth),
}

object AudioOutputRoute {
    private val media = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build()

    internal fun profile(context: Context): OutputProfile {
        val manager = context.getSystemService(AudioManager::class.java) ?: return OutputProfile.SPEAKER
        val routed = if (Build.VERSION.SDK_INT >= 33) {
            runCatching { manager.getAudioDevicesForAttributes(media) }.getOrDefault(emptyList())
        } else emptyList()
        val devices = routed.ifEmpty { manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).asList() }
        if (devices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP ||
                it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                it.type == AudioDeviceInfo.TYPE_HEARING_AID }) return OutputProfile.BLUETOOTH
        if (devices.any { it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES ||
                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_LINE_ANALOG }) return OutputProfile.WIRED
        return OutputProfile.SPEAKER
    }
}
