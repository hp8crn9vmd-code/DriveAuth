// SPDX-License-Identifier: AGPL-3.0-or-later
package app.driveauth.carlife

import java.io.ByteArrayOutputStream

/** Minimal protobuf (proto2) encoder: varint and length-delimited fields only, which is all CarLife uses. */
class ProtoWriter {
    private val out = ByteArrayOutputStream()

    fun int(field: Int, value: Long): ProtoWriter {
        varint((field shl 3).toLong())
        varint(value)
        return this
    }

    fun int(field: Int, value: Int): ProtoWriter = int(field, value.toLong())

    fun bool(field: Int, value: Boolean): ProtoWriter = int(field, if (value) 1 else 0)

    fun bytes(field: Int, value: ByteArray): ProtoWriter {
        varint(((field shl 3) or 2).toLong())
        varint(value.size.toLong())
        out.write(value)
        return this
    }

    fun string(field: Int, value: String): ProtoWriter = bytes(field, value.toByteArray(Charsets.UTF_8))

    fun message(field: Int, value: ProtoWriter): ProtoWriter = bytes(field, value.toByteArray())

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun varint(v: Long) {
        var x = v
        while (true) {
            if (x and 0x7FL.inv() == 0L) {
                out.write(x.toInt())
                return
            }
            out.write(((x and 0x7F) or 0x80).toInt())
            x = x ushr 7
        }
    }
}

/** A decoded protobuf field. [varint] is set for wire type 0, [bytes] for wire type 2. */
class ProtoField(val number: Int, val varint: Long, val bytes: ByteArray?)

/** Lenient protobuf decoder. Unknown wire types (fixed32/64) are skipped; a malformed body yields what was read. */
object ProtoReader {
    fun fields(data: ByteArray): List<ProtoField> {
        val result = ArrayList<ProtoField>()
        var p = 0
        fun varint(): Long? {
            var shift = 0
            var v = 0L
            while (p < data.size && shift < 64) {
                val b = data[p++].toInt() and 0xFF
                v = v or ((b and 0x7F).toLong() shl shift)
                if (b and 0x80 == 0) return v
                shift += 7
            }
            return null
        }
        while (p < data.size) {
            val key = varint() ?: break
            val number = (key ushr 3).toInt()
            when ((key and 7).toInt()) {
                0 -> result += ProtoField(number, varint() ?: break, null)
                2 -> {
                    val len = varint() ?: break
                    if (len < 0 || len > data.size - p) break
                    result += ProtoField(number, 0, data.copyOfRange(p, p + len.toInt()))
                    p += len.toInt()
                }
                1 -> p += 8
                5 -> p += 4
                else -> break
            }
        }
        return result
    }

    fun int(data: ByteArray, field: Int, default: Int = 0): Int =
        fields(data).lastOrNull { it.number == field && it.bytes == null }?.varint?.toInt() ?: default

    fun string(data: ByteArray, field: Int): String? =
        fields(data).lastOrNull { it.number == field && it.bytes != null }?.bytes?.toString(Charsets.UTF_8)
}
