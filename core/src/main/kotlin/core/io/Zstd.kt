package core.io

import core.external.Fzstd
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get

object Zstd {
    private val MAGIC = byteArrayOf(0x28, 0xB5.toByte(), 0x2F, 0xFD.toByte())
    private const val MAX_BLOCK_SIZE = 128 * 1024

    fun isZstd(data: Uint8Array): Boolean =
        data.length >= 4 &&
            MAGIC.indices.all { index -> (data[index].toInt() and 0xFF) == (MAGIC[index].toInt() and 0xFF) }

    fun decompress(data: Uint8Array): Uint8Array {
        if (!isZstd(data)) return data
        return runCatching {
            Fzstd.decompress(data)
        }.getOrElse {
            decompressRawFrame(data)
        }
    }

    /**
     * Writes a valid Zstandard frame consisting of raw (uncompressed) blocks.
     * Any compliant Zstandard decoder can read it.
     */
    fun compress(data: Uint8Array): Uint8Array {
        if (data.length <= 0) {
            return Uint8Array(
                arrayOf(
                    MAGIC[0],
                    MAGIC[1],
                    MAGIC[2],
                    MAGIC[3],
                    0x20.toByte(),
                    0x00.toByte(),
                    0x01.toByte(),
                    0x00.toByte(),
                    0x00.toByte(),
                ),
            )
        }
        val output = mutableListOf<Byte>()
        MAGIC.forEach { output.add(it) }
        if (data.length <= 0xFF) {
            output.add(0x20)
            output.add(data.length.toByte())
        } else if (data.length <= 0xFFFF + 256) {
            output.add(0x60)
            val size = data.length - 256
            output.add((size and 0xFF).toByte())
            output.add(((size shr 8) and 0xFF).toByte())
        } else {
            output.add(0xA0.toByte())
            val size = data.length
            output.add((size and 0xFF).toByte())
            output.add(((size shr 8) and 0xFF).toByte())
            output.add(((size shr 16) and 0xFF).toByte())
            output.add(((size shr 24) and 0xFF).toByte())
        }
        var offset = 0
        while (offset < data.length) {
            val blockSize = minOf(MAX_BLOCK_SIZE, data.length - offset)
            val last = offset + blockSize >= data.length
            var header = blockSize shl 3
            if (last) header = header or 1
            output.add((header and 0xFF).toByte())
            output.add(((header shr 8) and 0xFF).toByte())
            output.add(((header shr 16) and 0xFF).toByte())
            for (index in offset until offset + blockSize) {
                output.add(data[index].toInt().toByte())
            }
            offset += blockSize
        }
        return Uint8Array(output.toTypedArray())
    }

    private fun decompressRawFrame(data: Uint8Array): Uint8Array {
        var index = 4
        val descriptor = data[index++].toInt() and 0xFF
        val contentSizeFlag = descriptor ushr 6
        val singleSegment = (descriptor shr 5) and 1
        val checksum = (descriptor shr 2) and 1
        val dictionaryFlag = descriptor and 3
        if (singleSegment == 0) {
            index++ // window descriptor
        }
        index +=
            when (dictionaryFlag) {
                1 -> 1
                2 -> 2
                3 -> 4
                else -> 0
            }
        val sizeBytes =
            when {
                singleSegment == 1 && contentSizeFlag == 0 -> 1
                contentSizeFlag == 1 -> 2
                contentSizeFlag == 2 -> 4
                contentSizeFlag == 3 -> 8
                else -> 0
            }
        index += sizeBytes
        val output = mutableListOf<Byte>()
        while (index + 3 <= data.length) {
            val header =
                (data[index].toInt() and 0xFF) or
                    ((data[index + 1].toInt() and 0xFF) shl 8) or
                    ((data[index + 2].toInt() and 0xFF) shl 16)
            index += 3
            val last = (header and 1) != 0
            val type = (header shr 1) and 3
            val blockSize = header ushr 3
            if (type != 0) throw IllegalArgumentException("Unsupported compressed Zstandard block")
            if (index + blockSize > data.length) throw IllegalArgumentException("Truncated Zstandard block")
            for (blockIndex in 0 until blockSize) {
                output.add(data[index + blockIndex].toInt().toByte())
            }
            index += blockSize
            if (last) break
        }
        if (checksum == 1) index += 4
        return Uint8Array(output.toTypedArray())
    }
}
