// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

/** Phone facts sent to the head unit in MD_INFO. Filled from android.os.Build on the device. */
data class PhoneInfo(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val device: String,
    val product: String,
    val board: String,
    val hardware: String,
    val release: String,
    val sdkInt: Int,
    val buildId: String,
    val fingerprint: String,
    val incremental: String,
)

data class VideoInfo(val width: Int, val height: Int, val fps: Int)

data class TouchEvent(val action: Int, val x: Int, val y: Int, val x2: Int, val y2: Int)

/** Builders and parsers for the message bodies DriveAuth uses. */
object Bodies {
    fun versionMatch(matched: Boolean) = ProtoWriter().int(1, if (matched) 1 else 2).toByteArray()

    fun authenResult(ok: Boolean) = ProtoWriter().bool(1, ok).toByteArray()

    fun video(v: VideoInfo) = ProtoWriter().int(1, v.width).int(2, v.height).int(3, v.fps).toByteArray()

    fun parseVideo(body: ByteArray) =
        VideoInfo(ProtoReader.int(body, 1), ProtoReader.int(body, 2), ProtoReader.int(body, 3))

    fun frameRate(fps: Int) = ProtoWriter().int(1, fps).toByteArray()

    fun parseVersion(body: ByteArray) = ProtoReader.int(body, 1) to ProtoReader.int(body, 2)

    /**
     * Head units seen in the field reject or misbehave with sdk_int above 29 on new phones, so phones on
     * Android 13+ report 29. Older phones report their real level.
     */
    fun reportedSdk(sdkInt: Int) = if (sdkInt >= 33) 29 else sdkInt

    fun phoneInfo(p: PhoneInfo, carlifeVersion: String): ByteArray {
        val sdk = reportedSdk(p.sdkInt)
        return ProtoWriter()
            .string(1, "Android")
            .string(2, p.board)
            .string(4, p.brand)
            .string(7, p.device)
            .string(9, p.fingerprint)
            .string(10, p.hardware)
            .string(12, p.buildId)
            .string(13, p.manufacturer)
            .string(14, p.model)
            .string(15, p.product)
            .string(16, "unknown")
            .string(18, p.incremental)
            .string(19, p.release)
            .string(20, sdk.toString())
            .int(21, sdk)
            .string(23, "unknown")
            .string(24, carlifeVersion)
            .int(25, 1)
            .toByteArray()
    }

    /** MODULE_STATUS with every module idle. Protocol 2+ head units expect modules 8 and 9 too. */
    fun idleModules(huMajor: Int): ByteArray {
        val ids = if (huMajor >= 2) listOf(1, 2, 3, 4, 6, 8, 9) else listOf(1, 2, 3, 4, 6)
        val w = ProtoWriter().int(1, ids.size)
        ids.forEach { w.message(2, ProtoWriter().int(1, it).int(2, 0)) }
        return w.toByteArray()
    }

    /** MODULE_STATUS for a single module, sent when that module changes state. */
    fun moduleStatus(module: Int, status: Int): ByteArray =
        ProtoWriter().int(1, 1).message(2, ProtoWriter().int(1, module).int(2, status)).toByteArray()

    /** CARLIFE_DATA_SUBSCRIBE_DONE: echoes the requested module ids with a support flag. */
    fun subscribeDone(request: ByteArray, supported: Set<Int>): ByteArray {
        val ids = ProtoReader.fields(request).filter { it.number == 2 && it.bytes != null }
            .map { ProtoReader.int(it.bytes!!, 1) }
        val w = ProtoWriter().int(1, ids.size)
        ids.forEach { w.message(2, ProtoWriter().int(1, it).bool(2, it in supported)) }
        return w.toByteArray()
    }

    fun parseFeatureConfig(body: ByteArray): Map<String, Int> =
        ProtoReader.fields(body).filter { it.number == 2 && it.bytes != null }.mapNotNull {
            val key = ProtoReader.string(it.bytes!!, 1) ?: return@mapNotNull null
            key to ProtoReader.int(it.bytes, 2)
        }.toMap()

    fun parseTouch(body: ByteArray) = TouchEvent(
        ProtoReader.int(body, 1), ProtoReader.int(body, 2), ProtoReader.int(body, 3),
        ProtoReader.int(body, 4), ProtoReader.int(body, 5),
    )

    fun parseKey(body: ByteArray) = ProtoReader.int(body, 1)

    fun audioInit(sampleRate: Int, channels: Int, bits: Int) =
        ProtoWriter().int(1, sampleRate).int(2, channels).int(3, bits).toByteArray()
}
