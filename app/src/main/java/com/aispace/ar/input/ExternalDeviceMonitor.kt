package com.aispace.ar.input

import android.content.Context
import android.hardware.display.DisplayManager
import android.hardware.input.InputManager
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.view.InputDevice

data class ConnectedExternalDevices(
    val keyboards: List<String> = emptyList(),
    val miceOrTrackpads: List<String> = emptyList(),
    val audioOutputs: List<String> = emptyList(),
    val externalDisplays: Int = 0
)

class ExternalDeviceMonitor(private val context: Context) {

    fun snapshot(): ConnectedExternalDevices {
        val keyboards = mutableListOf<String>()
        val mice = mutableListOf<String>()
        val inputMgr = context.getSystemService(Context.INPUT_SERVICE) as? InputManager
        inputMgr?.inputDeviceIds?.forEach { id ->
            val dev = InputDevice.getDevice(id) ?: return@forEach
            if (dev.isVirtual) return@forEach
            val sources = dev.sources
            if ((sources and InputDevice.SOURCE_KEYBOARD) == InputDevice.SOURCE_KEYBOARD &&
                dev.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC
            ) {
                keyboards.add(dev.name)
            }
            if ((sources and InputDevice.SOURCE_MOUSE) == InputDevice.SOURCE_MOUSE ||
                (sources and InputDevice.SOURCE_TOUCHPAD) == InputDevice.SOURCE_TOUCHPAD
            ) {
                mice.add(dev.name)
            }
        }

        val audioOutputs = mutableListOf<String>()
        val audioMgr = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        audioMgr?.getDevices(AudioManager.GET_DEVICES_OUTPUTS)?.forEach { info ->
            when (info.type) {
                AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
                AudioDeviceInfo.TYPE_BLE_HEADSET,
                AudioDeviceInfo.TYPE_BLE_SPEAKER,
                AudioDeviceInfo.TYPE_WIRED_HEADSET,
                AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                AudioDeviceInfo.TYPE_USB_HEADSET -> {
                    audioOutputs.add(info.productName?.toString().orEmpty().ifEmpty { "Headphones" })
                }
            }
        }

        val displayMgr = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val extDisplays = (displayMgr?.displays?.size ?: 1) - 1

        return ConnectedExternalDevices(
            keyboards = keyboards.distinct(),
            miceOrTrackpads = mice.distinct(),
            audioOutputs = audioOutputs.distinct(),
            externalDisplays = extDisplays.coerceAtLeast(0)
        )
    }
}
