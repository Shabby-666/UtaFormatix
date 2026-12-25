package core.io

import core.exception.IllegalFileException
import core.external.JsZip
import core.external.WebCrypto
import core.model.DEFAULT_BPM
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.pitch.getAbsoluteData
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import kotlinx.coroutines.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToInt

/**
 * Pocket Singer project file (.ps_project), ported from LibreSVIP's `ps_project` plugin.
 * It is a ZIP archive containing `config.json` and a JSON project entry, optionally
 * protected with WinZip AES encryption.
 */
object PsProject {
    private const val PASSWORD = "a022ab39cb3b7b1de92ee441978c9e08"
    private const val CONFIG_ENTRY = "config.json"
    private const val DEFAULT_PROJECT_ENTRY = "ps_structure.ps"
    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.intValue(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.array(key: String): List<JsonElement> = (this[key] as? JsonArray)?.toList() ?: listOf()

    private fun Uint8Array.toBytes(): ByteArray = ByteArray(length) { this[it] }

    private fun bytesToUint8Array(bytes: ByteArray): Uint8Array = Uint8Array(Array(bytes.size) { bytes[it] })

    private data class ZipEntry(
        val name: String,
        val compressionMethod: Int,
        val compressedSize: Int,
        val uncompressedSize: Int,
        val localHeaderOffset: Int,
        val aesStrength: Int = 0,
    )

    private fun readCentralDirectory(bytes: ByteArray): List<ZipEntry> {
        var eocd = -1
        for (index in bytes.size - 22 downTo maxOf(0, bytes.size - 65558)) {
            if (readUInt32(bytes, index) == 0x06054B50L) {
                eocd = index
                break
            }
        }
        if (eocd < 0) throw IllegalFileException.IllegalPsProjectFile()
        val entryCount = readUInt16(bytes, eocd + 10)
        var offset = readUInt32(bytes, eocd + 16).toInt()
        val entries = mutableListOf<ZipEntry>()
        repeat(entryCount) {
            if (readUInt32(bytes, offset) != 0x02014B50L) {
                throw IllegalFileException.IllegalPsProjectFile()
            }
            val method = readUInt16(bytes, offset + 10)
            val compressedSize = readUInt32(bytes, offset + 20).toInt()
            val uncompressedSize = readUInt32(bytes, offset + 24).toInt()
            val nameLength = readUInt16(bytes, offset + 28)
            val extraLength = readUInt16(bytes, offset + 30)
            val commentLength = readUInt16(bytes, offset + 32)
            val localOffset = readUInt32(bytes, offset + 42).toInt()
            val name = bytes.copyOfRange(offset + 46, offset + 46 + nameLength).decodeToString()
            val extra = bytes.copyOfRange(offset + 46 + nameLength, offset + 46 + nameLength + extraLength)
            var aesStrength = 0
            var extraIndex = 0
            while (extraIndex + 4 <= extra.size) {
                val headerId = readUInt16(extra, extraIndex)
                val dataSize = readUInt16(extra, extraIndex + 2)
                if (headerId == 0x9901 && dataSize >= 7) {
                    if ((extra[extraIndex + 4].toInt() and 0xFF) == 0x41 &&
                        (extra[extraIndex + 5].toInt() and 0xFF) == 0x45
                    ) {
                        aesStrength = extra[extraIndex + 7].toInt() and 0xFF
                    }
                }
                extraIndex += 4 + dataSize
            }
            entries.add(
                ZipEntry(
                    name = name,
                    compressionMethod = method,
                    compressedSize = compressedSize,
                    uncompressedSize = uncompressedSize,
                    localHeaderOffset = localOffset,
                    aesStrength = aesStrength,
                ),
            )
            offset += 46 + nameLength + extraLength + commentLength
        }
        return entries
    }

    private suspend fun readEntry(
        bytes: ByteArray,
        entry: ZipEntry,
    ): ByteArray {
        if (readUInt32(bytes, entry.localHeaderOffset) != 0x04034B50L) {
            throw IllegalFileException.IllegalPsProjectFile()
        }
        val nameLength = readUInt16(bytes, entry.localHeaderOffset + 26)
        val extraLength = readUInt16(bytes, entry.localHeaderOffset + 28)
        val dataStart = entry.localHeaderOffset + 30 + nameLength + extraLength
        if (dataStart + entry.compressedSize > bytes.size) {
            throw IllegalFileException.IllegalPsProjectFile()
        }
        var payload = bytes.copyOfRange(dataStart, dataStart + entry.compressedSize)
        val actualMethod =
            if (entry.compressionMethod == 99) {
                payload = decryptWinZipAes(payload, entry.aesStrength)
                if (entry.aesStrength == 0) entry.uncompressedSize else 0
            } else {
                entry.compressionMethod
            }
        if (actualMethod == 8) {
            val inflated = inflateRaw(payload)
            return inflated ?: throw IllegalFileException.IllegalPsProjectFile()
        }
        if (actualMethod != 0) throw IllegalFileException.IllegalPsProjectFile()
        return payload
    }

    private suspend fun decryptWinZipAes(
        payload: ByteArray,
        strength: Int,
    ): ByteArray {
        val saltLength =
            when (strength) {
                1 -> 8
                2 -> 12
                3 -> 16
                else -> 8
            }
        val keyLength =
            when (strength) {
                2 -> 24
                3 -> 32
                else -> 16
            }
        if (payload.size < saltLength + 12) throw IllegalFileException.IllegalPsProjectFile()
        val salt = payload.copyOfRange(0, saltLength)
        val verify = payload.copyOfRange(saltLength, saltLength + 2)
        val ciphertext = payload.copyOfRange(saltLength + 2, payload.size - 10)
        val authCode = payload.copyOfRange(payload.size - 10, payload.size)
        val derived = pbkdf2Sha1(PASSWORD.encodeToByteArray(), salt, 1000, (keyLength + 12) * 8)
        if (!derived.copyOfRange(keyLength, keyLength + 2).contentEquals(verify)) {
            throw IllegalFileException.IllegalPsProjectFile()
        }
        val encryptionKey = derived.copyOfRange(0, keyLength)
        val authKey = derived.copyOfRange(keyLength + 2, keyLength + 12)
        val expectedAuth = hmacSha1(authKey, ciphertext).copyOfRange(0, 10)
        if (!expectedAuth.contentEquals(authCode)) throw IllegalFileException.IllegalPsProjectFile()
        val counter = ByteArray(16)
        counter[0] = 1
        return aesCtrDecrypt(encryptionKey, counter, ciphertext)
    }

    private suspend fun pbkdf2Sha1(
        password: ByteArray,
        salt: ByteArray,
        iterations: Int,
        bits: Int,
    ): ByteArray {
        val baseKey = importRawKey(password, "PBKDF2", arrayOf("deriveBits"))
        val algorithm =
            jsObject(
                "name" to "PBKDF2",
                "hash" to "SHA-1",
                "salt" to bytesToUint8Array(salt),
                "iterations" to iterations,
            )
        val derived = WebCrypto.subtle.deriveBits(algorithm, baseKey, bits).await()
        return Uint8Array(derived).toBytes()
    }

    private suspend fun hmacSha1(
        key: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val signKey = importRawKey(key, "HMAC", arrayOf("sign"))
        val signature = WebCrypto.subtle.sign("HMAC", signKey, bytesToUint8Array(data)).await()
        return Uint8Array(signature).toBytes()
    }

    private suspend fun aesCtrDecrypt(
        key: ByteArray,
        counter: ByteArray,
        data: ByteArray,
    ): ByteArray {
        val aesKey = importRawKey(key, "AES-CTR", arrayOf("encrypt"))
        val algorithm =
            jsObject(
                "name" to "AES-CTR",
                "counter" to bytesToUint8Array(counter),
                "length" to 128,
            )
        val decrypted = WebCrypto.subtle.encrypt(algorithm, aesKey, bytesToUint8Array(data)).await()
        return Uint8Array(decrypted).toBytes()
    }

    private suspend fun importRawKey(
        key: ByteArray,
        algorithm: String,
        usages: Array<String>,
    ): dynamic =
        WebCrypto.subtle
            .importKey(
                "raw",
                bytesToUint8Array(key),
                algorithm,
                false,
                usages,
            ).await()

    private fun jsObject(vararg pairs: Pair<String, Any?>): dynamic {
        val result = js("({})")
        pairs.forEach { (key, value) -> result[key] = value }
        return result
    }

    private suspend fun inflateRaw(data: ByteArray): ByteArray? {
        val header = mutableListOf<Byte>()

        fun addInt(value: Int) {
            for (shift in 0 until 32 step 8) header.add(((value ushr shift) and 0xFF).toByte())
        }

        fun addShort(value: Int) {
            header.add((value and 0xFF).toByte())
            header.add(((value ushr 8) and 0xFF).toByte())
        }
        addInt(0x04034B50)
        addShort(20)
        addShort(0)
        addShort(8)
        addShort(0)
        addShort(0)
        addInt(0)
        addInt(data.size)
        addInt(data.size)
        addShort(1)
        addShort(0)
        header.add('a'.code.toByte())
        header.addAll(data.toTypedArray())
        val loaded: dynamic = JsZip().loadAsync(bytesToUint8Array(header.toByteArray())).await()
        val entry: dynamic = loaded.file("a") ?: return null
        val result = entry.async("uint8array").await() as? Uint8Array ?: return null
        return result.toBytes()
    }

    private fun readUInt16(
        bytes: ByteArray,
        index: Int,
    ): Int = (bytes[index].toInt() and 0xFF) or ((bytes[index + 1].toInt() and 0xFF) shl 8)

    private fun readUInt32(
        bytes: ByteArray,
        index: Int,
    ): Long =
        (bytes[index].toLong() and 0xFF) or
            ((bytes[index + 1].toLong() and 0xFF) shl 8) or
            ((bytes[index + 2].toLong() and 0xFF) shl 16) or
            ((bytes[index + 3].toLong() and 0xFF) shl 24)

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val bytes = Uint8Array(file.readAsArrayBuffer()).toBytes()
        val entries = readCentralDirectory(bytes)
        val configBytes =
            entries
                .firstOrNull { it.name == CONFIG_ENTRY }
                ?.let { readEntry(bytes, it) }
                ?: throw IllegalFileException.IllegalPsProjectFile()
        val config =
            runCatching { json.parseToJsonElement(configBytes.decodeToString()).jsonObject }
                .getOrElse { throw IllegalFileException.IllegalPsProjectFile() }
        val projectEntryName = config.string("aceFileName") ?: DEFAULT_PROJECT_ENTRY
        val projectBytes =
            entries
                .firstOrNull { it.name == projectEntryName }
                ?.let { readEntry(bytes, it) }
                ?: throw IllegalFileException.IllegalPsProjectFile()
        val root =
            runCatching { json.parseToJsonElement(projectBytes.decodeToString()).jsonObject }
                .getOrElse { throw IllegalFileException.IllegalPsProjectFile() }
        val songInfo = root.obj("songInfo")
        val bpm = songInfo?.number("bpm") ?: DEFAULT_BPM
        val timeSignatures =
            listOf(
                TimeSignature(
                    measurePosition = 0,
                    numerator = songInfo?.intValue("beatOfBar") ?: 4,
                    denominator = 4,
                ),
            )
        val version = root.intValue("version") ?: 3
        val tracks =
            root.array("tracks").mapIndexedNotNull { index, element ->
                val track = element as? JsonObject ?: return@mapIndexedNotNull null
                val notes = mutableListOf<Note>()
                val pitch = mutableListOf<Pair<Long, Double?>>()
                for (noteElement in track.array("notes")) {
                    val note = noteElement as? JsonObject ?: continue
                    val startTicks = secondsToTicks(note.number("startTime") ?: 0.0, bpm)
                    val endTicks = secondsToTicks(note.number("endTime") ?: 0.0, bpm)
                    val key = (note.intValue("pitch") ?: 60) - if (version < 3) 12 else 0
                    val lyric =
                        if ((note.intValue("graphemeIndex") ?: 0) == 0) {
                            note.string("word") ?: note.string("grapheme") ?: ""
                        } else {
                            "+"
                        }
                    if (endTicks <= startTicks) continue
                    notes.add(
                        Note(
                            id = notes.size,
                            key = key,
                            lyric = lyric,
                            tickOn = startTicks,
                            tickOff = endTicks,
                        ),
                    )
                    val bends = note.array("pitchBends").ifEmpty { note.array("userPitch") }
                    val points =
                        bends.mapNotNull { bendElement ->
                            val bend = bendElement as? JsonObject ?: return@mapNotNull null
                            val x = secondsToTicks(bend.number("time") ?: 0.0, bpm)
                            val y = (bend.number("pitch") ?: 0.0) + key
                            x to y
                        }
                    if (points.isNotEmpty()) {
                        if (pitch.isEmpty()) pitch.add(0L to null)
                        pitch.add(points.first().first to null)
                        points.forEach { (x, y) -> pitch.add(x to y) }
                        pitch.add((points.last().first + 1) to null)
                    }
                }
                Track(
                    id = index,
                    name = index.toString(),
                    notes = notes.sortedBy { it.tickOn }.mapIndexed { i, note -> note.copy(id = i) },
                    pitch = Pitch(pitch, isAbsolute = true).takeIf { pitch.any { it.second != null } },
                )
            }
        return Project(
            format = Format.PsProject,
            inputFiles = listOf(file),
            name = songInfo?.string("name")?.ifEmpty { null } ?: file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = listOf(Tempo(0, bpm)),
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun secondsToTicks(
        seconds: Double,
        bpm: Double,
    ): Long = (seconds * bpm * TICKS_IN_BEAT / 60.0).roundToInt().toLong()

    private fun ticksToSeconds(
        ticks: Long,
        bpm: Double,
    ): Double = ticks * 60.0 / (bpm * TICKS_IN_BEAT)

    suspend fun generate(
        project: Project,
        features: List<core.model.FeatureConfig> = listOf(),
    ): ExportResult {
        val tempo = project.tempos.firstOrNull() ?: Tempo.default
        val bpm = tempo.bpm
        val exportPitch = features.contains(core.model.FeatureConfig.ConvertPitch)
        val songInfo =
            buildJsonObject {
                put("start", 0)
                put("firstBeatOffset", 0.0)
                put(
                    "scale",
                    buildJsonArray { listOf(60, 62, 64, 65, 67, 69, 71, 72).forEach { add(JsonPrimitive(it)) } },
                )
                put("key", "C")
                put("segmentOfBeat", 2)
                put(
                    "operateScale",
                    buildJsonArray { listOf(60, 62, 64, 65, 67, 69, 71, 72).forEach { add(JsonPrimitive(it)) } },
                )
                put("bpm", bpm)
                put("duration", 0.0)
                put("beatOfBar", project.timeSignatures.firstOrNull()?.numerator ?: 4)
                put("name", project.name)
            }
        val tracks =
            buildJsonArray {
                project.tracks.forEach { track ->
                    val absolutePitch = if (exportPitch) track.pitch?.getAbsoluteData(track.notes) else null
                    add(
                        buildJsonObject {
                            put("mute", false)
                            put("solo", false)
                            put("pan", 0.0)
                            put("language", 0)
                            put("lyric", track.notes.joinToString("") { it.lyric })
                            put(
                                "notes",
                                buildJsonArray {
                                    track.notes.forEach { note ->
                                        val bends =
                                            buildJsonArray {
                                                if (absolutePitch != null) {
                                                    for ((x, y) in absolutePitch) {
                                                        if (y == null || x !in note.tickOn..note.tickOff) continue
                                                        add(
                                                            buildJsonObject {
                                                                put("time", ticksToSeconds(x, bpm))
                                                                put("pitch", y - note.key)
                                                            },
                                                        )
                                                    }
                                                }
                                            }
                                        add(
                                            buildJsonObject {
                                                put("startTime", ticksToSeconds(note.tickOn, bpm))
                                                put("endTime", ticksToSeconds(note.tickOff, bpm))
                                                put("pitch", note.key)
                                                put("word", note.lyric)
                                                put("graphemeCount", 1)
                                                put("graphemeIndex", 0)
                                                put("pitchBends", bends)
                                            },
                                        )
                                    }
                                },
                            )
                        },
                    )
                }
            }
        val projectObject =
            buildJsonObject {
                put("songInfo", songInfo)
                put("tracks", tracks)
                put("version", 3)
            }
        val configObject =
            buildJsonObject {
                put("aceFileName", DEFAULT_PROJECT_ENTRY)
            }
        val archive =
            buildZip(
                mapOf(
                    CONFIG_ENTRY to json.encodeToString(JsonObject.serializer(), configObject).encodeToByteArray(),
                    DEFAULT_PROJECT_ENTRY to
                        json.encodeToString(JsonObject.serializer(), projectObject).encodeToByteArray(),
                ),
            )
        val blob = Blob(arrayOf(bytesToUint8Array(archive)), BlobPropertyBag("application/zip"))
        val notifications =
            if (exportPitch) listOf(core.model.ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.PsProject.getFileName(project.name), notifications)
    }

    private fun buildZip(entries: Map<String, ByteArray>): ByteArray {
        val output = mutableListOf<Byte>()
        val central = mutableListOf<ByteArray>()

        fun writeShort(value: Int) {
            output.add((value and 0xFF).toByte())
            output.add(((value ushr 8) and 0xFF).toByte())
        }

        fun writeInt(value: Int) {
            for (shift in 0 until 32 step 8) output.add(((value ushr shift) and 0xFF).toByte())
        }
        for ((name, content) in entries) {
            val nameBytes = name.encodeToByteArray()
            val crc = crc32(content)
            val offset = output.size
            writeInt(0x04034B50)
            writeShort(20)
            writeShort(0)
            writeShort(0)
            writeShort(0)
            writeShort(0)
            writeInt(crc)
            writeInt(content.size)
            writeInt(content.size)
            writeShort(nameBytes.size)
            writeShort(0)
            output.addAll(nameBytes.toTypedArray())
            output.addAll(content.toTypedArray())

            val record = mutableListOf<Byte>()

            fun addShort(value: Int) {
                record.add((value and 0xFF).toByte())
                record.add(((value ushr 8) and 0xFF).toByte())
            }

            fun addInt(value: Int) {
                for (shift in 0 until 32 step 8) record.add(((value ushr shift) and 0xFF).toByte())
            }
            addInt(0x02014B50)
            addShort(20)
            addShort(20)
            addShort(0)
            addShort(0)
            addShort(0)
            addShort(0)
            addInt(crc)
            addInt(content.size)
            addInt(content.size)
            addShort(nameBytes.size)
            addShort(0)
            addShort(0)
            addShort(0)
            addShort(0)
            addInt(0)
            addInt(offset)
            record.addAll(nameBytes.toTypedArray())
            central.add(record.toByteArray())
        }
        val centralOffset = output.size
        central.forEach { output.addAll(it.toTypedArray()) }
        val centralSize = output.size - centralOffset
        writeInt(0x06054B50)
        writeShort(0)
        writeShort(0)
        writeShort(entries.size)
        writeShort(entries.size)
        writeInt(centralSize)
        writeInt(centralOffset)
        writeShort(0)
        return output.toByteArray()
    }

    private fun crc32(data: ByteArray): Int {
        var crc = -1
        for (byte in data) {
            crc = crc xor (byte.toInt() and 0xFF)
            repeat(8) {
                crc = if (crc and 1 != 0) (crc ushr 1) xor 0xEDB88320.toInt() else crc ushr 1
            }
        }
        return crc xor -1
    }
}
