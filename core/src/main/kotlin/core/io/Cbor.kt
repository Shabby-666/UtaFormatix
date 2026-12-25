package core.io

import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8Array
import kotlin.math.pow

sealed class CborValue {
    data class CborInt(
        val value: Long,
    ) : CborValue()

    data class CborFloat(
        val value: Double,
    ) : CborValue()

    data class CborBool(
        val value: Boolean,
    ) : CborValue()

    object CborNull : CborValue()

    data class CborText(
        val value: String,
    ) : CborValue()

    data class CborBytes(
        val value: ByteArray,
    ) : CborValue() {
        override fun equals(other: Any?): Boolean = other is CborBytes && value.contentEquals(other.value)

        override fun hashCode(): Int = value.contentHashCode()
    }

    data class CborArray(
        val items: List<CborValue>,
    ) : CborValue()

    data class CborMap(
        val entries: List<Pair<CborValue, CborValue>>,
    ) : CborValue() {
        operator fun get(key: String): CborValue? =
            entries.firstOrNull { (k, _) -> k is CborText && k.value == key }?.second

        fun text(key: String): String? = (get(key) as? CborText)?.value

        fun int(key: String): Long? =
            when (val value = get(key)) {
                is CborInt -> value.value
                is CborFloat -> value.value.toLong()
                else -> null
            }

        fun double(key: String): Double? =
            when (val value = get(key)) {
                is CborInt -> value.value.toDouble()
                is CborFloat -> value.value
                else -> null
            }

        fun bool(key: String): Boolean? = (get(key) as? CborBool)?.value

        fun bytes(key: String): ByteArray? = (get(key) as? CborBytes)?.value

        fun array(key: String): List<CborValue>? = (get(key) as? CborArray)?.items

        fun map(key: String): CborMap? = get(key) as? CborMap
    }
}

object Cbor {
    fun decode(source: Uint8Array): CborValue {
        val reader = Reader(source.buffer, source.byteOffset, source.length)
        return reader.readValue()
    }

    fun encode(value: CborValue): Uint8Array {
        val output = Writer()
        output.writeValue(value)
        return Uint8Array(output.bytes.toTypedArray())
    }

    private class Reader(
        buffer: ArrayBuffer,
        byteOffset: Int,
        private val length: Int,
    ) {
        private val view = DataView(buffer, byteOffset, length)
        private var index = 0

        fun readValue(): CborValue {
            val initial = readUInt8()
            val major = initial ushr 5
            val additional = initial and 0x1F
            return when (major) {
                0 -> CborValue.CborInt(readArgument(additional))
                1 -> CborValue.CborInt(-1L - readArgument(additional))
                2 -> {
                    val size = readArgument(additional).toInt()
                    CborValue.CborBytes(readBytes(size))
                }
                3 -> {
                    val size = readArgument(additional).toInt()
                    CborValue.CborText(readBytes(size).decodeToString())
                }
                4 -> {
                    val size = readArgument(additional).toInt()
                    CborValue.CborArray(List(size) { readValue() })
                }
                5 -> {
                    val size = readArgument(additional).toInt()
                    CborValue.CborMap(List(size) { readValue() to readValue() })
                }
                6 -> {
                    readArgument(additional)
                    readValue()
                }
                7 ->
                    when (additional) {
                        20 -> CborValue.CborBool(false)
                        21 -> CborValue.CborBool(true)
                        22, 23 -> CborValue.CborNull
                        24 -> CborValue.CborInt(readUInt8().toLong())
                        25 -> CborValue.CborFloat(readFloat16())
                        26 -> CborValue.CborFloat(view.getFloat32(index, true).toDouble().also { index += 4 })
                        27 -> CborValue.CborFloat(view.getFloat64(index, true).also { index += 8 })
                        else -> CborValue.CborNull
                    }
                else -> CborValue.CborNull
            }
        }

        private fun readArgument(additional: Int): Long =
            when {
                additional < 24 -> additional.toLong()
                additional == 24 -> readUInt8().toLong()
                additional == 25 -> readUInt16().toLong()
                additional == 26 -> readUInt32()
                additional == 27 -> readUInt64()
                else -> additional.toLong()
            }

        private fun readUInt8(): Int = view.getUint8(index++).toInt() and 0xFF

        private fun readUInt16(): Int {
            val value = (readUInt8() shl 8) or readUInt8()
            return value
        }

        private fun readUInt32(): Long {
            var value = 0L
            repeat(4) { value = (value shl 8) or readUInt8().toLong() }
            return value
        }

        private fun readUInt64(): Long {
            var value = 0L
            repeat(8) { value = (value shl 8) or readUInt8().toLong() }
            return value
        }

        private fun readBytes(size: Int): ByteArray {
            if (size < 0 || index + size > length) throw IllegalArgumentException("Invalid CBOR data")
            val result = ByteArray(size) { view.getUint8(index + it).toByte() }
            index += size
            return result
        }

        private fun readFloat16(): Double {
            val half = readUInt16()
            val sign = if (half and 0x8000 != 0) -1.0 else 1.0
            val exponent = (half ushr 10) and 0x1F
            val mantissa = half and 0x3FF
            return when (exponent) {
                0 -> sign * mantissa / 1024.0 * 6.103515625e-5
                31 -> if (mantissa == 0) sign * Double.POSITIVE_INFINITY else Double.NaN
                else -> sign * (1.0 + mantissa / 1024.0) * 2.0.pow(exponent - 15)
            }
        }
    }

    private class Writer {
        val bytes = mutableListOf<Byte>()

        fun writeValue(value: CborValue) {
            when (value) {
                is CborValue.CborInt -> {
                    if (value.value >= 0) {
                        writeMajor(0, value.value)
                    } else {
                        writeMajor(1, -1L - value.value)
                    }
                }
                is CborValue.CborFloat -> {
                    writeByte(0xFB)
                    writeDouble(value.value)
                }
                is CborValue.CborBool -> writeByte(if (value.value) 0xF5 else 0xF4)
                CborValue.CborNull -> writeByte(0xF6)
                is CborValue.CborText -> {
                    val content = value.value.encodeToByteArray()
                    writeMajor(3, content.size.toLong())
                    content.forEach { writeByte(it.toInt()) }
                }
                is CborValue.CborBytes -> {
                    writeMajor(2, value.value.size.toLong())
                    value.value.forEach { writeByte(it.toInt()) }
                }
                is CborValue.CborArray -> {
                    writeMajor(4, value.items.size.toLong())
                    value.items.forEach { writeValue(it) }
                }
                is CborValue.CborMap -> {
                    writeMajor(5, value.entries.size.toLong())
                    value.entries.forEach { (key, entryValue) ->
                        writeValue(key)
                        writeValue(entryValue)
                    }
                }
            }
        }

        private fun writeMajor(
            major: Int,
            argument: Long,
        ) {
            val prefix = major shl 5
            when {
                argument < 24 -> writeByte(prefix or argument.toInt())
                argument <= 0xFF -> {
                    writeByte(prefix or 24)
                    writeByte(argument.toInt())
                }
                argument <= 0xFFFF -> {
                    writeByte(prefix or 25)
                    writeByte((argument ushr 8).toInt())
                    writeByte(argument.toInt())
                }
                argument <= 0xFFFFFFFFL -> {
                    writeByte(prefix or 26)
                    for (shift in 24 downTo 0 step 8) writeByte((argument ushr shift).toInt())
                }
                else -> {
                    writeByte(prefix or 27)
                    for (shift in 56 downTo 0 step 8) writeByte((argument ushr shift).toInt())
                }
            }
        }

        private fun writeByte(value: Int) {
            bytes.add((value and 0xFF).toByte())
        }

        private fun writeDouble(value: Double) {
            val buffer = ArrayBuffer(8)
            DataView(buffer).setFloat64(0, value, true)
            val view = DataView(buffer)
            for (index in 0 until 8) writeByte(view.getUint8(index).toInt())
        }
    }
}
