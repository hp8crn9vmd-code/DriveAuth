// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecordingConfiguration
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import app.driveauth.Status
import app.driveauth.carlife.Message

/**
 * The car's microphone as the phone's microphone. A system AudioPolicy mix of type "recorders" injects the head
 * unit's PCM (16 kHz mono) into recordings that use the microphone presets. While any app records with one of those,
 * [MicGate] asks the head unit to send its microphone. Needs desktop access (MODIFY_AUDIO_ROUTING).
 */
class CarMic(private val context: Context, send: (Message) -> Unit) {
    private val gate = MicGate(send)
    private val main = Handler(Looper.getMainLooper())
    private val am = context.getSystemService(AudioManager::class.java)
    private var policy: Any? = null
    private var track: AudioTrack? = null

    private val callback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) = refresh(configs)
    }

    fun start(): Boolean {
        try {
            val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
            val mix = recorderMix()
            val builderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
            val builder = builderClass.getConstructor(Context::class.java).newInstance(context)
            builderClass.getMethod("addMix", mixClass).invoke(builder, mix)
            val p = builderClass.getMethod("build").invoke(builder)!!
            val result = AudioManager::class.java.getMethod("registerAudioPolicy", p.javaClass).invoke(am, p) as Int
            if (result != 0) throw IllegalStateException("registerAudioPolicy returned $result")
            policy = p
            val t = p.javaClass.getMethod("createAudioTrackSource", mixClass).invoke(p, mix) as AudioTrack
            t.play()
            track = t
        } catch (e: Throwable) {
            Status.log("Car microphone unavailable: ${e.javaClass.simpleName}: ${e.message}")
            stop()
            return false
        }
        am.registerAudioRecordingCallback(callback, main)
        refresh(am.activeRecordingConfigurations)
        Status.log("Car microphone ready.")
        return true
    }

    private fun recorderMix(): Any {
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val rb = ruleBuilderClass.getConstructor().newInstance()
        val addRule = ruleBuilderClass.getMethod("addRule", AudioAttributes::class.java, Int::class.javaPrimitiveType)
        val setPreset = AudioAttributes.Builder::class.java.getMethod("setCapturePreset", Int::class.javaPrimitiveType)
        for (preset in PRESETS) {
            val attrs = AudioAttributes.Builder().also { setPreset.invoke(it, preset) }.build()
            addRule.invoke(rb, attrs, RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET)
        }
        val rule = ruleBuilderClass.getMethod("build").invoke(rb)
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mb = mixBuilderClass.getConstructor(rule.javaClass).newInstance(rule)
        mixBuilderClass.getMethod("setFormat", AudioFormat::class.java).invoke(mb, FORMAT)
        mixBuilderClass.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mb, ROUTE_FLAG_LOOP_BACK)
        return mixBuilderClass.getMethod("build").invoke(mb)!!
    }

    private fun refresh(configs: List<AudioRecordingConfiguration>) {
        val recording = configs.any { it.clientAudioSource in PRESETS }
        if (recording != gate.open) Status.log(if (recording) "An app is recording: using the car microphone." else "Car microphone released.")
        gate.update(recording)
    }

    /** Head-unit microphone PCM from the VR channel. */
    fun onData(pcm: ByteArray) {
        track?.write(pcm, 0, pcm.size, AudioTrack.WRITE_NON_BLOCKING)
    }

    fun stop() {
        runCatching { am.unregisterAudioRecordingCallback(callback) }
        if (gate.open) gate.update(false)
        track?.let { runCatching { it.stop() }; it.release() }
        track = null
        val p = policy ?: return
        policy = null
        runCatching { AudioManager::class.java.getMethod("unregisterAudioPolicy", p.javaClass).invoke(am, p) }
    }

    private companion object {
        const val RULE_MATCH_ATTRIBUTE_CAPTURE_PRESET = 2
        const val ROUTE_FLAG_LOOP_BACK = 2
        val PRESETS = setOf(
            MediaRecorder.AudioSource.DEFAULT,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.VOICE_COMMUNICATION,
        )
        val FORMAT: AudioFormat = AudioFormat.Builder()
            .setSampleRate(16_000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
    }
}
