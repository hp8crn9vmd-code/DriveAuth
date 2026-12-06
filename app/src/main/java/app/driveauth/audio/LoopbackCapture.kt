// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.audio

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder

/**
 * Captures what desktop apps play. Needs the shell-level access from desktop access (MODIFY_AUDIO_ROUTING,
 * CAPTURE_AUDIO_OUTPUT).
 *
 * Preferred: a system AudioPolicy with loopback mixes, so matched sound is taken away from the phone speaker and
 * Bluetooth and only reaches the car. The AudioPolicy classes are system APIs, so they are used by reflection.
 * Fallback: REMOTE_SUBMIX, which copies the output (sound also stays on the phone) and has no separate prompt stream.
 */
class LoopbackCapture(private val context: Context) {
    class Streams(val media: AudioRecord, val navigation: AudioRecord?, val mode: String)

    private var policy: Any? = null

    fun open(): Streams {
        try {
            return openPolicy()
        } catch (e: Throwable) {
            close()
            val media = openSubmix()
            return Streams(media, null, "REMOTE_SUBMIX (loopback refused: ${e.javaClass.simpleName})")
        }
    }

    private fun openPolicy(): Streams {
        val mediaMix = mix(MEDIA_FORMAT, AudioAttributes.USAGE_MEDIA, AudioAttributes.USAGE_GAME, AudioAttributes.USAGE_UNKNOWN)
        val navMix = mix(NAV_FORMAT, AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        val builderClass = Class.forName("android.media.audiopolicy.AudioPolicy\$Builder")
        val mixClass = Class.forName("android.media.audiopolicy.AudioMix")
        val builder = builderClass.getConstructor(Context::class.java).newInstance(context)
        builderClass.getMethod("addMix", mixClass).invoke(builder, mediaMix)
        builderClass.getMethod("addMix", mixClass).invoke(builder, navMix)
        val p = builderClass.getMethod("build").invoke(builder)!!
        val am = context.getSystemService(AudioManager::class.java)
        val result = AudioManager::class.java.getMethod("registerAudioPolicy", p.javaClass).invoke(am, p) as Int
        if (result != 0) throw IllegalStateException("registerAudioPolicy returned $result")
        policy = p
        val sink = p.javaClass.getMethod("createAudioRecordSink", mixClass)
        val media = sink.invoke(p, mediaMix) as AudioRecord
        val nav = sink.invoke(p, navMix) as AudioRecord
        return Streams(media, nav, "loopback")
    }

    private fun mix(format: AudioFormat, vararg usages: Int): Any {
        val ruleBuilderClass = Class.forName("android.media.audiopolicy.AudioMixingRule\$Builder")
        val rb = ruleBuilderClass.getConstructor().newInstance()
        val addRule = ruleBuilderClass.getMethod("addRule", AudioAttributes::class.java, Int::class.javaPrimitiveType)
        for (u in usages) addRule.invoke(rb, AudioAttributes.Builder().setUsage(u).build(), RULE_MATCH_ATTRIBUTE_USAGE)
        val rule = ruleBuilderClass.getMethod("build").invoke(rb)
        val mixBuilderClass = Class.forName("android.media.audiopolicy.AudioMix\$Builder")
        val mb = mixBuilderClass.getConstructor(rule.javaClass).newInstance(rule)
        mixBuilderClass.getMethod("setFormat", AudioFormat::class.java).invoke(mb, format)
        mixBuilderClass.getMethod("setRouteFlags", Int::class.javaPrimitiveType).invoke(mb, ROUTE_FLAG_LOOP_BACK)
        return mixBuilderClass.getMethod("build").invoke(mb)!!
    }

    @SuppressLint("MissingPermission")
    private fun openSubmix(): AudioRecord {
        val min = AudioRecord.getMinBufferSize(48_000, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        return AudioRecord.Builder()
            .setAudioSource(MediaRecorder.AudioSource.REMOTE_SUBMIX)
            .setAudioFormat(MEDIA_FORMAT)
            .setBufferSizeInBytes(maxOf(min, 3840 * 8))
            .build()
    }

    fun close() {
        val p = policy ?: return
        policy = null
        runCatching {
            val am = context.getSystemService(AudioManager::class.java)
            AudioManager::class.java.getMethod("unregisterAudioPolicy", p.javaClass).invoke(am, p)
        }
    }

    companion object {
        private const val RULE_MATCH_ATTRIBUTE_USAGE = 1
        private const val ROUTE_FLAG_LOOP_BACK = 2

        val MEDIA_FORMAT: AudioFormat = AudioFormat.Builder()
            .setSampleRate(48_000).setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
        val NAV_FORMAT: AudioFormat = AudioFormat.Builder()
            .setSampleRate(16_000).setChannelMask(AudioFormat.CHANNEL_IN_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build()
    }
}
