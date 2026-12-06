// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import java.nio.ByteBuffer

/** One CarLife message after both headers are removed. [time] is 0 for CMD and TOUCH. */
class Message(val channel: Int, val type: Int, val body: ByteArray, val time: Int = 0) {
    override fun toString() = "Message(ch=$channel type=0x${type.toString(16)} len=${body.size})"
}

class ProtocolError(message: String) : Exception(message)

/** Encodes messages for the USB link: an 8-byte outer header, then the inner header and body. */
object FrameEncoder {
    /** Returns (outer header, inner message). USB writes them as two separate transfers. */
    fun encode(m: Message): Pair<ByteArray, ByteArray> {
        val inner = innerBytes(m)
        val outer = ByteBuffer.allocate(8).putInt(m.channel).putInt(inner.size).array()
        return outer to inner
    }

    /** Inner message alone: the TCP (Wi-Fi) form, one socket per channel. */
    fun innerBytes(m: Message): ByteArray =
        if (Channel.hasShortHeader(m.channel)) {
            require(m.body.size <= 0xFFFF) { "CMD body too large: ${m.body.size}" }
            ByteBuffer.allocate(8 + m.body.size)
                .putShort(m.body.size.toShort()).putShort(0).putInt(m.type).put(m.body).array()
        } else {
            ByteBuffer.allocate(12 + m.body.size)
                .putInt(m.body.size).putInt(m.time).putInt(m.type).put(m.body).array()
        }
}

/**
 * Stream parser for the USB link. Feed raw bytes in any chunking; complete messages come out.
 *
 * Some head units send the inner header and its body in separate outer frames. A frame that holds only an inner
 * header announcing a non-empty body is kept, and later frames on the same channel are appended until the body is
 * complete.
 */
class FrameParser(private val maxMessage: Int = 4 * 1024 * 1024) {
    private var buf = ByteArray(64 * 1024)
    private var size = 0
    private val pending = HashMap<Int, PendingInner>()

    private class PendingInner(val header: ByteArray, val need: Int) {
        val body = java.io.ByteArrayOutputStream()
    }

    fun feed(data: ByteArray, offset: Int = 0, length: Int = data.size): List<Message> {
        ensure(size + length)
        System.arraycopy(data, offset, buf, size, length)
        size += length
        val out = ArrayList<Message>()
        var p = 0
        while (size - p >= 8) {
            val channel = readInt(p)
            val len = readInt(p + 4)
            if (!Channel.isValid(channel)) throw ProtocolError("bad channel $channel")
            if (len < 0 || len > maxMessage) throw ProtocolError("bad length $len on channel $channel")
            if (size - p - 8 < len) break
            frame(channel, buf.copyOfRange(p + 8, p + 8 + len))?.let(out::add)
            p += 8 + len
        }
        if (p > 0) {
            System.arraycopy(buf, p, buf, 0, size - p)
            size -= p
        }
        return out
    }

    private fun frame(channel: Int, payload: ByteArray): Message? {
        val held = pending[channel]
        if (held != null) {
            held.body.write(payload)
            if (held.body.size() < held.need) return null
            pending.remove(channel)
            return inner(channel, held.header + held.body.toByteArray())
        }
        val headerLen = if (Channel.hasShortHeader(channel)) 8 else 12
        if (payload.size == headerLen) {
            val declared = declaredLength(channel, payload)
            if (declared in 1..maxMessage) {
                pending[channel] = PendingInner(payload, declared)
                return null
            }
        }
        return inner(channel, payload)
    }

    private fun declaredLength(channel: Int, inner: ByteArray): Int {
        val bb = ByteBuffer.wrap(inner)
        return if (Channel.hasShortHeader(channel)) bb.short.toInt() and 0xFFFF else bb.int
    }

    private fun inner(channel: Int, inner: ByteArray): Message {
        val bb = ByteBuffer.wrap(inner)
        return if (Channel.hasShortHeader(channel)) {
            if (inner.size < 8) throw ProtocolError("short CMD header on channel $channel")
            val len = bb.short.toInt() and 0xFFFF
            bb.short
            val type = bb.int
            Message(channel, type, inner.copyOfRange(8, minOf(inner.size, 8 + len)))
        } else {
            if (inner.size < 12) throw ProtocolError("short data header on channel $channel")
            val len = bb.int
            val time = bb.int
            val type = bb.int
            Message(channel, type, inner.copyOfRange(12, minOf(inner.size, 12 + maxOf(0, len))), time)
        }
    }

    private fun readInt(p: Int) = ByteBuffer.wrap(buf, p, 4).int

    private fun ensure(n: Int) {
        if (n > buf.size) buf = buf.copyOf(maxOf(n, buf.size * 2))
    }
}
