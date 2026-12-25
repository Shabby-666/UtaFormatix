package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.ExportNotification
import core.model.ExportResult
import core.model.FeatureConfig
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.TICKS_IN_BEAT
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.contains
import core.process.pitch.getRelativeData
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File

/**
 * ACE Studio project file (.acep / .acet), ported from LibreSVIP's `acep` plugin.
 * The content is a JSON or CBOR document wrapped in a Zstandard frame, optionally
 * encrypted with AES for older project versions.
 */
object Acep {
    private val json = Json { ignoreUnknownKeys = true }
    private const val BASE64_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    private fun Uint8Array.toBytes(): ByteArray = ByteArray(length) { this[it] }

    private fun bytesToUint8Array(bytes: ByteArray): Uint8Array = Uint8Array(Array(bytes.size) { bytes[it] })

    private fun base64Encode(bytes: ByteArray): String =
        buildString {
            var index = 0
            while (index < bytes.size) {
                val b0 = bytes[index++].toInt() and 0xFF
                val b1 = if (index < bytes.size) bytes[index++].toInt() and 0xFF else -1
                val b2 = if (index < bytes.size) bytes[index++].toInt() and 0xFF else -1
                append(BASE64_CHARS[b0 ushr 2])
                append(BASE64_CHARS[((b0 and 3) shl 4) or (if (b1 >= 0) b1 ushr 4 else 0)])
                append(if (b1 >= 0) BASE64_CHARS[((b1 and 15) shl 2) or (if (b2 >= 0) b2 ushr 6 else 0)] else '=')
                append(if (b2 >= 0) BASE64_CHARS[b2 and 0x3F] else '=')
            }
        }

    private fun base64Decode(text: String): ByteArray {
        val cleaned = text.filter { it in BASE64_CHARS }
        val output = mutableListOf<Byte>()
        var buffer = 0
        var bits = 0
        for (char in cleaned) {
            buffer = (buffer shl 6) or BASE64_CHARS.indexOf(char)
            bits += 6
            if (bits >= 8) {
                bits -= 8
                output.add(((buffer ushr bits) and 0xFF).toByte())
            }
        }
        return output.toByteArray()
    }

    private fun jsonToCbor(element: JsonElement): CborValue.CborMap {
        val root = element as? JsonObject ?: throw IllegalFileException.IllegalAcepFile()
        return jsonElementToCbor(root) as CborValue.CborMap
    }

    private fun jsonElementToCbor(element: JsonElement): CborValue =
        when (element) {
            is JsonObject ->
                CborValue.CborMap(
                    element.entries.map { (key, value) ->
                        CborValue.CborText(key) to jsonElementToCbor(value)
                    },
                )
            is JsonArray -> CborValue.CborArray(element.map { jsonElementToCbor(it) })
            is JsonPrimitive ->
                when {
                    element.isString -> CborValue.CborText(element.content)
                    element.content == "true" -> CborValue.CborBool(true)
                    element.content == "false" -> CborValue.CborBool(false)
                    element.content == "null" -> CborValue.CborNull
                    else ->
                        element.content.toDoubleOrNull()?.let { CborValue.CborFloat(it) }
                            ?: CborValue.CborText(element.content)
                }
        }

    private fun decodeRaw(content: ByteArray): CborValue.CborMap {
        val text = content.decodeToString()
        if (text.trimStart().startsWith("{")) {
            return jsonToCbor(
                runCatching { json.parseToJsonElement(text) }
                    .getOrElse { throw IllegalFileException.IllegalAcepFile() },
            )
        }
        return runCatching { Cbor.decode(bytesToUint8Array(content)) as? CborValue.CborMap }
            .getOrNull() ?: throw IllegalFileException.IllegalAcepFile()
    }

    private fun decodeContainer(data: Uint8Array): CborValue.CborMap {
        val bytes = data.toBytes()
        if (bytes.size >= 5 && bytes.copyOfRange(0, 5).decodeToString() == "ACEP2") {
            val view = DataView(data.buffer, data.byteOffset, data.byteLength)
            val contentOffset = view.getFloat64(8, true).toLong()
            val compressedSize = view.getFloat64(16, true).toInt()
            val start = contentOffset.toInt()
            if (start < 0 || compressedSize < 0 || start + compressedSize > bytes.size) {
                throw IllegalFileException.IllegalAcepFile()
            }
            val compressed = bytes.copyOfRange(start, start + compressedSize)
            val decompressed = Zstd.decompress(bytesToUint8Array(compressed)).toBytes()
            return decodeRaw(decompressed)
        }
        val text = bytes.decodeToString()
        if (text.trimStart().startsWith("{")) {
            val wrapper =
                runCatching { json.parseToJsonElement(text) as? JsonObject }
                    .getOrNull() ?: throw IllegalFileException.IllegalAcepFile()
            val encoded = wrapper["content"] as? JsonPrimitive ?: throw IllegalFileException.IllegalAcepFile()
            val compressed = base64Decode(encoded.content)
            val decompressed =
                if (Zstd.isZstd(bytesToUint8Array(compressed))) {
                    Zstd.decompress(bytesToUint8Array(compressed)).toBytes()
                } else {
                    compressed
                }
            return decodeRaw(decompressed)
        }
        val decompressed =
            if (Zstd.isZstd(data)) Zstd.decompress(data).toBytes() else bytes
        return decodeRaw(decompressed)
    }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val data = Uint8Array(file.readAsArrayBuffer())
        val root =
            runCatching { decodeContainer(data) }
                .getOrElse { throw IllegalFileException.IllegalAcepFile() }
        val timeSignatures =
            root
                .array("timeSignatures")
                .orEmpty()
                .mapNotNull { it as? CborValue.CborMap }
                .map {
                    TimeSignature(
                        measurePosition = it.int("barPos")?.toInt() ?: 0,
                        numerator = it.int("numerator")?.toInt() ?: 4,
                        denominator = it.int("denominator")?.toInt() ?: 4,
                    )
                }.ifEmpty { listOf(TimeSignature.default) }
        val firstBarLength = barLength(timeSignatures.first())
        val tempos =
            shiftTempos(
                root
                    .array("tempos")
                    .orEmpty()
                    .mapNotNull { it as? CborValue.CborMap }
                    .map { Tempo(it.int("position") ?: 0L, it.double("bpm") ?: DEFAULT_BPM) },
                firstBarLength,
            )
        val tracks =
            root
                .array("tracks")
                .orEmpty()
                .mapNotNull { it as? CborValue.CborMap }
                .mapIndexedNotNull { index, track ->
                    if (track.text("type") != "sing") return@mapIndexedNotNull null
                    val notes = mutableListOf<Note>()
                    val pitch = mutableListOf<Pair<Long, Double?>>()
                    for (pattern in track.array("patterns").orEmpty().mapNotNull { it as? CborValue.CborMap }) {
                        val patternPos = (pattern.double("pos") ?: 0.0).toLong()
                        for (note in pattern.array("notes").orEmpty().mapNotNull { it as? CborValue.CborMap }) {
                            val pos = (note.double("pos") ?: 0.0).toLong() + patternPos
                            val dur = (note.double("dur") ?: 0.0).toLong()
                            if (dur <= 0) continue
                            notes.add(
                                Note(
                                    id = notes.size,
                                    key = note.int("pitch")?.toInt() ?: 60,
                                    lyric = note.text("lyric") ?: "",
                                    tickOn = pos,
                                    tickOff = pos + dur,
                                    phoneme = note.text("syllable")?.takeIf { it.isNotEmpty() },
                                ),
                            )
                        }
                        val parameters = pattern.map("parameters")
                        val curves = parameters?.array("pitchDelta").orEmpty()
                        for (curve in curves.mapNotNull { it as? CborValue.CborMap }) {
                            val offset = curve.int("offset") ?: 0L
                            val values =
                                curve.array("values").orEmpty().mapIndexedNotNull { i, value ->
                                    val number =
                                        when (value) {
                                            is CborValue.CborInt -> value.value.toDouble()
                                            is CborValue.CborFloat -> value.value
                                            else -> return@mapIndexedNotNull null
                                        }
                                    (offset + i) to number
                                }
                            if (values.isEmpty()) continue
                            if (pitch.isEmpty()) pitch.add(0L to null)
                            pitch.add(values.first().first to null)
                            values.forEach { (x, y) -> pitch.add(x to y) }
                            pitch.add((values.last().first + 1) to null)
                        }
                    }
                    Track(
                        id = index,
                        name = track.text("name") ?: "Track ${index + 1}",
                        notes = notes.sortedBy { it.tickOn }.mapIndexed { i, note -> note.copy(id = i) },
                        pitch = Pitch(pitch, isAbsolute = false).takeIf { pitch.any { it.second != null } },
                    )
                }
        return Project(
            format = Format.Acep,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos.ifEmpty { listOf(Tempo.default) },
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun barLength(signature: TimeSignature): Long =
        (TICKS_IN_BEAT * 4L * signature.numerator / signature.denominator.coerceAtLeast(1))

    private fun shiftTempos(
        source: List<Tempo>,
        firstBarLength: Long,
    ): List<Tempo> =
        if (source.isEmpty()) {
            listOf(Tempo.default)
        } else {
            listOf(source.first()) +
                source.drop(1).map { it.copy(tickPosition = it.tickPosition + firstBarLength) }
        }

    private fun skipTempos(
        source: List<Tempo>,
        firstBarLength: Long,
    ): List<Tempo> {
        val result =
            source
                .filter { it.tickPosition >= firstBarLength }
                .map { it.copy(tickPosition = it.tickPosition - firstBarLength) }
                .toMutableList()
        if (result.isEmpty() || result.first().tickPosition > 0) {
            val previous = source.lastOrNull { it.tickPosition <= firstBarLength } ?: Tempo.default
            result.add(0, previous.copy(tickPosition = 0))
        }
        return result
    }

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig> = listOf(),
    ): ExportResult {
        val timeSignatures = project.timeSignatures.ifEmpty { listOf(TimeSignature.default) }
        val firstBarLength = barLength(timeSignatures.first())
        val exportPitch = features.contains(core.model.Feature.ConvertPitch)
        val content =
            buildJsonObject {
                put("version", 9)
                put("beatsPerBar", timeSignatures.first().numerator)
                put("duration", project.tracks.maxOfOrNull { t -> t.notes.maxOfOrNull { it.tickOff } ?: 0L } ?: 0L)
                put(
                    "timeSignatures",
                    buildJsonArray {
                        timeSignatures.forEach { signature ->
                            add(
                                buildJsonObject {
                                    put("barPos", signature.measurePosition)
                                    put("numerator", signature.numerator)
                                    put("denominator", signature.denominator)
                                },
                            )
                        }
                    },
                )
                put(
                    "tempos",
                    buildJsonArray {
                        skipTempos(project.tempos, firstBarLength).forEach { tempo ->
                            add(
                                buildJsonObject {
                                    put("bpm", tempo.bpm)
                                    put("position", tempo.tickPosition)
                                },
                            )
                        }
                    },
                )
                put("master", buildJsonObject { put("gain", 0.0) })
                put(
                    "tracks",
                    buildJsonArray {
                        project.tracks.forEach { track ->
                            add(
                                buildJsonObject {
                                    put("type", "sing")
                                    put("name", track.name)
                                    put("gain", 0.0)
                                    put("mute", false)
                                    put("solo", false)
                                    put("singers", buildJsonArray {})
                                    put(
                                        "patterns",
                                        buildJsonArray {
                                            val patternStart =
                                                (track.notes.firstOrNull()?.tickOn ?: 0L).coerceAtLeast(240L) - 240L
                                            val patternDuration =
                                                ((track.notes.lastOrNull()?.tickOff ?: 0L) - patternStart)
                                                    .coerceAtLeast(0L)
                                            val relative =
                                                if (exportPitch) track.pitch?.getRelativeData(track.notes) else null
                                            val pitchValues =
                                                buildPitchCurves(relative, patternStart, patternDuration)
                                            add(
                                                buildJsonObject {
                                                    put("name", track.name)
                                                    put("pos", patternStart)
                                                    put("dur", patternDuration)
                                                    put("clipPos", 0)
                                                    put("clipDur", patternDuration)
                                                    put(
                                                        "notes",
                                                        buildJsonArray {
                                                            track.notes.forEach { note ->
                                                                add(
                                                                    buildJsonObject {
                                                                        put("pos", note.tickOn - patternStart)
                                                                        put("dur", note.length)
                                                                        put("pitch", note.key)
                                                                        put("lyric", note.lyric)
                                                                        put("syllable", note.phoneme ?: "")
                                                                    },
                                                                )
                                                            }
                                                        },
                                                    )
                                                    put(
                                                        "parameters",
                                                        buildJsonObject {
                                                            put("pitchDelta", pitchValues)
                                                        },
                                                    )
                                                },
                                            )
                                        },
                                    )
                                },
                            )
                        }
                    },
                )
            }
        val rawContent = json.encodeToString(JsonObject.serializer(), content).encodeToByteArray()
        val compressed = Zstd.compress(bytesToUint8Array(rawContent)).toBytes()
        val wrapper =
            buildJsonObject {
                put("compressMethod", "zstd")
                put("salt", "")
                put("version", 1000)
                put("content", base64Encode(compressed))
            }
        val blob =
            Blob(arrayOf(json.encodeToString(JsonObject.serializer(), wrapper)), BlobPropertyBag("application/json"))
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Acep.getFileName(project.name), notifications)
    }

    private fun buildPitchCurves(
        relative: List<Pair<Long, Double>>?,
        start: Long,
        duration: Long,
    ): JsonArray =
        buildJsonArray {
            if (relative == null || relative.isEmpty() || duration <= 0) return@buildJsonArray
            val points = mutableMapOf<Long, Double>()
            for ((x, y) in relative) {
                if (x in start..(start + duration)) points[x] = y
            }
            if (points.isEmpty()) return@buildJsonArray
            val count = duration.toInt().coerceAtMost(1_000_000)
            val values = mutableListOf<JsonElement>()
            for (offset in 0 until count) {
                val x = start + offset
                values.add(
                    points[x]?.let { JsonPrimitive(it) }
                        ?: interpolate(relative, x)?.let { JsonPrimitive(it) }
                        ?: JsonPrimitive(0.0),
                )
            }
            add(
                buildJsonObject {
                    put("type", "data")
                    put("offset", start)
                    put("values", buildJsonArray { values.forEach { add(it) } })
                },
            )
        }

    private fun interpolate(
        points: List<Pair<Long, Double>>,
        x: Long,
    ): Double? {
        if (points.isEmpty()) return null
        val rightIndex = points.indexOfFirst { it.first >= x }
        if (rightIndex < 0) return null
        if (points[rightIndex].first == x) return points[rightIndex].second
        if (rightIndex == 0) return null
        val left = points[rightIndex - 1]
        val right = points[rightIndex]
        val ratio = (x - left.first).toDouble() / (right.first - left.first)
        return left.second + (right.second - left.second) * ratio
    }
}
