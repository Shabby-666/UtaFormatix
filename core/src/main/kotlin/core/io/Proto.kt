package core.io

import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get

/** Minimal protobuf wire-format codec for binary project formats. */
internal sealed class PbValue {
    data class Varint(
        val value: Long,
    ) : PbValue()

    data class Fixed32(
        val value: Float,
    ) : PbValue()

    data class Fixed64(
        val value: Double,
    ) : PbValue()

    data class Bytes(
        val value: ByteArray,
    ) : PbValue() {
        override fun equals(other: Any?): Boolean = other is Bytes && value.contentEquals(other.value)

        override fun hashCode(): Int = value.contentHashCode()
    }
}

internal class PbMessage(
    private val fields: Map<Int, List<PbValue>>,
) {
    fun values(field: Int): List<PbValue> = fields[field].orEmpty()

    fun int(field: Int): Int = (values(field).firstOrNull() as? PbValue.Varint)?.value?.toInt() ?: 0

    fun long(field: Int): Long = (values(field).firstOrNull() as? PbValue.Varint)?.value ?: 0L

    fun bool(field: Int): Boolean = long(field) != 0L

    fun float(field: Int): Float = (values(field).firstOrNull() as? PbValue.Fixed32)?.value ?: 0f

    fun double(field: Int): Double = (values(field).firstOrNull() as? PbValue.Fixed64)?.value ?: 0.0

    fun bytes(field: Int): ByteArray? = (values(field).firstOrNull() as? PbValue.Bytes)?.value

    fun string(field: Int): String = bytes(field)?.decodeToString() ?: ""

    fun messages(field: Int): List<PbMessage> =
        values(field).mapNotNull { (it as? PbValue.Bytes)?.value?.toPbMessage() }
}

internal fun ByteArray.toPbMessage(): PbMessage {
    val fields = mutableMapOf<Int, MutableList<PbValue>>()
    var index = 0

    fun readVarint(): Long {
        var result = 0L
        var shift = 0
        while (shift < 64) {
            if (index >= size) throw IllegalArgumentException("Truncated protobuf varint")
            val byte = this[index++].toInt() and 0xFF
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
        throw IllegalArgumentException("Invalid protobuf varint")
    }

    fun readBytes(length: Int): ByteArray {
        if (length < 0 || index + length > size) throw IllegalArgumentException("Truncated protobuf data")
        val result = copyOfRange(index, index + length)
        index += length
        return result
    }
    while (index < size) {
        val tag = readVarint().toInt()
        val field = tag ushr 3
        val wireType = tag and 7
        if (field <= 0) throw IllegalArgumentException("Invalid protobuf tag")
        val value =
            when (wireType) {
                0 -> PbValue.Varint(readVarint())
                1 -> PbValue.Fixed64(Double.fromBits(readVarint()))
                2 -> PbValue.Bytes(readBytes(readVarint().toInt()))
                5 ->
                    PbValue.Fixed32(
                        Float.fromBits(
                            readBytes(4).let { b ->
                                (b[0].toInt() and 0xFF) or
                                    ((b[1].toInt() and 0xFF) shl 8) or
                                    ((b[2].toInt() and 0xFF) shl 16) or
                                    ((b[3].toInt() and 0xFF) shl 24)
                            },
                        ),
                    )
                else -> throw IllegalArgumentException("Unsupported protobuf wire type")
            }
        fields.getOrPut(field) { mutableListOf() }.add(value)
    }
    return PbMessage(fields)
}

internal fun Uint8Array.toPbMessage(): PbMessage = ByteArray(length) { this[it] }.toPbMessage()

internal class PbWriter {
    private val fields = mutableMapOf<Int, MutableList<PbValue>>()

    fun int(
        field: Int,
        value: Int,
    ) {
        if (value != 0) add(field, PbValue.Varint(value.toLong()))
    }

    fun long(
        field: Int,
        value: Long,
    ) {
        if (value != 0L) add(field, PbValue.Varint(value))
    }

    fun bool(
        field: Int,
        value: Boolean,
    ) {
        if (value) add(field, PbValue.Varint(1L))
    }

    fun float(
        field: Int,
        value: Float,
    ) {
        if (value != 0f) add(field, PbValue.Fixed32(value))
    }

    fun double(
        field: Int,
        value: Double,
    ) {
        if (value != 0.0) add(field, PbValue.Fixed64(value))
    }

    fun bytes(
        field: Int,
        value: ByteArray,
    ) {
        if (value.isNotEmpty()) add(field, PbValue.Bytes(value))
    }

    fun bytes(
        field: Int,
        value: Uint8Array,
    ) {
        if (value.length > 0) bytes(field, ByteArray(value.length) { value[it] })
    }

    fun string(
        field: Int,
        value: String,
    ) {
        if (value.isNotEmpty()) bytes(field, value.encodeToByteArray())
    }

    fun message(
        field: Int,
        value: PbWriter.() -> Unit,
    ) {
        bytes(field, pbEncode(value))
    }

    fun encode(): Uint8Array {
        val output = mutableListOf<Byte>()

        fun writeVarint(value: Long) {
            var current = value
            while (current and -0x80L != 0L) {
                output.add(((current and 0x7F or 0x80).toInt()).toByte())
                current = current ushr 7
            }
            output.add((current and 0x7F).toInt().toByte())
        }
        for ((field, values) in fields.entries.sortedBy { it.key }) {
            for (value in values) {
                when (value) {
                    is PbValue.Varint -> {
                        writeVarint(((field shl 3) or 0).toLong())
                        writeVarint(value.value)
                    }
                    is PbValue.Fixed64 -> {
                        writeVarint(((field shl 3) or 1).toLong())
                        val bits = value.value.toBits()
                        for (shift in 0 until 64 step 8) {
                            output.add(((bits ushr shift) and 0xFF).toInt().toByte())
                        }
                    }
                    is PbValue.Bytes -> {
                        writeVarint(((field shl 3) or 2).toLong())
                        writeVarint(value.value.size.toLong())
                        value.value.forEach { output.add(it) }
                    }
                    is PbValue.Fixed32 -> {
                        writeVarint(((field shl 3) or 5).toLong())
                        val bits = value.value.toBits()
                        for (shift in 0 until 32 step 8) {
                            output.add(((bits ushr shift) and 0xFF).toInt().toByte())
                        }
                    }
                }
            }
        }
        return Uint8Array(output.toTypedArray())
    }

    private fun add(
        field: Int,
        value: PbValue,
    ) {
        fields.getOrPut(field) { mutableListOf() }.add(value)
    }
}

internal fun pbEncode(block: PbWriter.() -> Unit): Uint8Array = PbWriter().apply(block).encode()
