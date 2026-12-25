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
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.model.contains
import core.process.pitch.getAbsoluteData
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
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
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * DiffScope Project Exchange Format (.dspx), ported from LibreSVIP's `dspx` plugin.
 * The document is a JSON model wrapped in a Zstandard frame.
 */
object Dspx {
    private const val PARAM_VALUE_SCALE = 8064000.0
    private const val PITCH_MAX = 12800.0
    private const val SAMPLE_INTERVAL = 5

    private val json = Json { ignoreUnknownKeys = true }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.number(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.intValue(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.bool(key: String): Boolean? =
        (this[key] as? JsonPrimitive)?.let {
            when (it.content) {
                "true" -> true
                "false" -> false
                else -> null
            }
        }

    private fun JsonObject.objectValue(key: String): JsonObject? = this[key].asObjectOrNull()

    private fun JsonObject.arrayValue(key: String): List<JsonElement> = (this[key] as? JsonArray)?.toList() ?: listOf()

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val raw = Uint8Array(file.readAsArrayBuffer())
        val bytes = Zstd.decompress(raw)
        val text = ByteArray(bytes.length) { bytes.get(it) }.decodeToString()
        val root =
            runCatching { json.parseToJsonElement(text).jsonObject }
                .getOrNull() ?: throw IllegalFileException.IllegalDspxFile()
        if (root.string("version") != "1.0.0") throw IllegalFileException.IllegalDspxFile()
        val content = root.objectValue("content") ?: throw IllegalFileException.IllegalDspxFile()
        val global = content.objectValue("global")
        val timeline = content.objectValue("timeline") ?: throw IllegalFileException.IllegalDspxFile()

        val tempos =
            lastBy(
                timeline.arrayValue("tempos").mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val pos = obj.intValue("pos") ?: 0
                    val bpm = obj.number("value") ?: return@mapNotNull null
                    pos to Tempo(pos.toLong(), bpm)
                },
            ).map { it.second }.toMutableList()
        if (tempos.isEmpty() || tempos.first().tickPosition > 0) {
            tempos.add(0, Tempo(0, DEFAULT_BPM))
        }
        val timeSignatures =
            lastBy(
                timeline.arrayValue("timeSignatures").mapNotNull { element ->
                    val obj = element as? JsonObject ?: return@mapNotNull null
                    val index = obj.intValue("index") ?: 0
                    val numerator = obj.intValue("numerator") ?: 4
                    val denominator = obj.intValue("denominator") ?: 4
                    index to TimeSignature(index, numerator, denominator)
                },
            ).map { it.second }.toMutableList()
        if (timeSignatures.isEmpty() || timeSignatures.first().measurePosition > 0) {
            timeSignatures.add(0, TimeSignature(0, 4, 4))
        }
        val tracks = mutableListOf<Track>()
        content.arrayValue("tracks").forEach { trackElement ->
            val trackObject = trackElement as? JsonObject ?: return@forEach
            val trackName = trackObject.string("name") ?: "Track"
            trackObject.arrayValue("clips").forEach { clipElement ->
                val clip = clipElement as? JsonObject ?: return@forEach
                if (clip.string("type") != "singing") return@forEach
                val clipName = clip.string("name")?.ifEmpty { null } ?: trackName
                val clipTime = clip.objectValue("time")
                val clipPos = clipTime?.intValue("pos") ?: 0
                val clipStartField = clipTime?.intValue("clipStart") ?: 0
                val clipStart = clipPos - clipStartField
                val sourceNotes =
                    clip.arrayValue("notes").mapNotNull { noteElement ->
                        val note = noteElement as? JsonObject ?: return@mapNotNull null
                        val length = note.intValue("length") ?: 0
                        val lyric = note.string("lyric") ?: ""
                        if (length <= 0 || lyric.trim().isEmpty()) return@mapNotNull null
                        val pos = note.intValue("pos") ?: 0
                        Note(
                            id = 0,
                            key = note.intValue("keyNum") ?: 60,
                            lyric = lyric,
                            tickOn = pos.toLong() + clipStart,
                            tickOff = pos.toLong() + clipStart + length,
                        )
                    }
                val pitch =
                    clip
                        .objectValue("params")
                        ?.objectValue("pitch")
                        ?.let { parsePitch(it, clipStart) }
                tracks.add(
                    Track(
                        id = tracks.size,
                        name = clipName,
                        notes = sourceNotes.mapIndexed { index, note -> note.copy(id = index) },
                        pitch = pitch,
                    ),
                )
            }
        }
        return Project(
            format = Format.Dspx,
            inputFiles = listOf(file),
            name = global?.string("name")?.ifEmpty { null } ?: file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = timeSignatures.first().measurePosition,
            importWarnings = listOf(),
        )
    }

    private fun <T> lastBy(items: List<Pair<Int, T>>): List<Pair<Int, T>> {
        val map = linkedMapOf<Int, T>()
        items.forEach { (key, value) -> map[key] = value }
        return map.entries.map { it.key to it.value }.sortedBy { it.first }
    }

    private fun parsePitch(
        parameter: JsonObject,
        coordinateOffset: Int,
    ): Pitch? {
        val edited = parameter.arrayValue("edited")
        val transform = parameter.arrayValue("transform")
        val original = parameter.arrayValue("original")
        val relevant = edited + transform + original
        val bounds =
            relevant
                .mapNotNull { curveBounds(it as? JsonObject) }
                .let { list ->
                    if (list.isEmpty()) null else list.minOf { it.first } to list.maxOf { it.second }
                } ?: return null
        val start = ceilToInterval(bounds.first)
        val end = floorToInterval(bounds.second)
        if (start > end) return null
        val data = mutableListOf<Pair<Long, Double?>>()
        var lastX: Long? = null
        var tick = start
        while (tick <= end) {
            val source =
                evaluateAnchor(edited, tick)
                    ?: evaluateFree(edited, tick)
                    ?: evaluateAnchor(original, tick)
                    ?: evaluateFree(original, tick)
            if (source == null) {
                if (lastX != null) {
                    data.add((lastX + coordinateOffset) to null)
                    lastX = null
                }
            } else {
                var normalized = source / PARAM_VALUE_SCALE
                val transformValue =
                    evaluateAnchor(transform, tick) ?: evaluateFree(transform, tick)
                if (transformValue != null) {
                    normalized *= 2 * transformValue / PARAM_VALUE_SCALE
                }
                val cents = normalized.coerceIn(0.0, 1.0) * PITCH_MAX
                val x = tick + coordinateOffset
                if (lastX == null) {
                    data.add(x.toLong() to null)
                }
                data.add(x.toLong() to cents / 100.0)
                lastX = x.toLong()
            }
            tick += SAMPLE_INTERVAL
        }
        if (lastX != null) {
            data.add((lastX + coordinateOffset) to null)
        }
        return data
            .takeIf { points -> points.any { it.second != null } }
            ?.let { Pitch(it, isAbsolute = true) }
    }

    private fun curveBounds(curve: JsonObject?): Pair<Int, Int>? {
        if (curve == null) return null
        return when (curve.string("type")) {
            "free" -> {
                val values = curve.arrayValue("values")
                if (values.isEmpty()) return null
                val start = curve.intValue("start") ?: 0
                val step = curve.intValue("step") ?: SAMPLE_INTERVAL
                start to start + step * (values.size - 1)
            }
            "anchor" -> {
                val nodes = curve.arrayValue("nodes").mapNotNull { it as? JsonObject }
                if (nodes.isEmpty()) return null
                val start = curve.intValue("start") ?: 0
                val positions = nodes.map { start + (it.intValue("x") ?: 0) }
                positions.min() to positions.max()
            }
            else -> null
        }
    }

    private fun clampStored(value: Double): Double = value.coerceIn(0.0, PARAM_VALUE_SCALE)

    private fun evaluateFree(
        curves: List<JsonElement>,
        position: Int,
    ): Double? {
        var result: Double? = null
        for (element in curves) {
            val curve = element as? JsonObject ?: continue
            if (curve.string("type") != "free") continue
            val values = curve.arrayValue("values").mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
            if (values.isEmpty()) continue
            val start = curve.intValue("start") ?: 0
            val step = curve.intValue("step") ?: SAMPLE_INTERVAL
            val relative = position - start
            val lastOffset = step * (values.size - 1)
            if (relative < 0 || relative > lastOffset) continue
            val leftIndex = relative / step
            val remainder = relative % step
            val leftValue = clampStored(values[leftIndex])
            if (remainder == 0) {
                result = leftValue
            } else {
                val rightIndex = leftIndex + 1
                if (rightIndex >= values.size) continue
                val rightValue = clampStored(values[rightIndex])
                result = leftValue + (rightValue - leftValue) * remainder / step
            }
        }
        return result
    }

    private data class AnchorNode(
        val x: Int,
        val y: Double,
        val interp: String,
    )

    private fun evaluateAnchor(
        curves: List<JsonElement>,
        position: Int,
    ): Double? {
        val nodes =
            curves
                .mapNotNull { it as? JsonObject }
                .filter { it.string("type") == "anchor" }
                .flatMap { curve ->
                    val start = curve.intValue("start") ?: 0
                    val raw =
                        curve
                            .arrayValue("nodes")
                            .mapNotNull { nodeElement ->
                                val node = nodeElement as? JsonObject ?: return@mapNotNull null
                                AnchorNode(
                                    x = start + (node.intValue("x") ?: 0),
                                    y = clampStored(node.number("y") ?: 0.0),
                                    interp = node.string("interp") ?: "none",
                                )
                            }.toMutableList()
                    if (raw.isNotEmpty()) raw[raw.size - 1] = raw.last().copy(interp = "none")
                    raw
                }.groupBy { it.x }
                .map { it.value.first() }
                .sortedBy { it.x }
        if (nodes.isEmpty()) return null
        val exact = nodes.firstOrNull { it.x == position }
        if (exact != null) return exact.y
        var left: AnchorNode? = null
        var right: AnchorNode? = null
        for (node in nodes) {
            if (node.x < position) {
                left = node
            } else if (node.x > position && right == null) {
                right = node
            }
        }
        if (left == null || right == null) return null
        if (left.interp == "none") return null
        val ratio = (position - left.x).toDouble() / (right.x - left.x)
        if (left.interp == "linear") return left.y + (right.y - left.y) * ratio
        // Smooth cubic fallback for hermite/non-linear interpolation.
        val ratio2 = ratio * ratio
        val ratio3 = ratio2 * ratio
        return left.y * (2 * ratio3 - 3 * ratio2 + 1) + right.y * (-2 * ratio3 + 3 * ratio2)
    }

    private fun ceilToInterval(value: Int): Int = ceil(value / SAMPLE_INTERVAL.toDouble()).toInt() * SAMPLE_INTERVAL

    private fun floorToInterval(value: Int): Int = floor(value / SAMPLE_INTERVAL.toDouble()).toInt() * SAMPLE_INTERVAL

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig> = listOf(),
    ): ExportResult {
        val exportPitch = features.contains(core.model.Feature.ConvertPitch)
        val tempos =
            lastBy(
                project.tempos
                    .filter { it.bpm.isFinite() }
                    .map {
                        it.tickPosition
                            .coerceAtLeast(0)
                            .toInt()
                            .coerceAtMost(Int.MAX_VALUE) to
                            Tempo(it.tickPosition.coerceAtLeast(0), it.bpm.coerceIn(10.0, 1000.0))
                    },
            ).map { it.second }
                .toMutableList()
        if (tempos.none { it.tickPosition == 0L }) {
            tempos.add(0, Tempo(0, DEFAULT_BPM))
            tempos.sortBy { it.tickPosition }
        }
        val timeSignatures =
            lastBy(
                project.timeSignatures.map {
                    it.measurePosition.coerceAtLeast(0) to it
                },
            ).map { it.second }.toMutableList()
        val validDenominators = setOf(1, 2, 4, 8, 16, 32, 64, 128)
        val normalizedTimeSignatures =
            timeSignatures
                .map {
                    it.copy(
                        numerator = it.numerator.coerceAtLeast(1),
                        denominator = if (it.denominator in validDenominators) it.denominator else 4,
                    )
                }.toMutableList()
        if (normalizedTimeSignatures.none { it.measurePosition == 0 }) {
            normalizedTimeSignatures.add(0, TimeSignature(0, 4, 4))
            normalizedTimeSignatures.sortBy { it.measurePosition }
        }
        val finalTimeSignatures = normalizedTimeSignatures
        val tracks =
            project.tracks.map { track ->
                val sourceNotes =
                    track.notes.filter { it.length > 0 && it.lyric.trim().isNotEmpty() }
                val absolutePitch =
                    if (exportPitch) track.pitch?.getAbsoluteData(track.notes) else null
                val pitchPositions =
                    absolutePitch
                        .orEmpty()
                        .filter { it.second != null }
                        .map { it.first.toInt() }
                val positions = mutableListOf(0) + sourceNotes.map { it.tickOn.toInt() } + pitchPositions
                val origin = positions.minOrNull() ?: 0
                val clipStartField = (-origin).coerceAtLeast(0)
                val notes =
                    sourceNotes.map { note ->
                        buildJsonObject {
                            put("pos", (note.tickOn - origin).coerceAtLeast(0))
                            put("length", note.length.coerceAtLeast(1))
                            put("keyNum", note.key.coerceIn(0, 127))
                            put("centShift", 0)
                            put("language", "")
                            put("lyric", note.lyric)
                            put(
                                "pronunciation",
                                buildJsonObject {
                                    put("original", "")
                                    put("edited", "")
                                },
                            )
                            put(
                                "phonemes",
                                buildJsonObject {
                                    put("original", buildJsonArray {})
                                    put("edited", buildJsonArray {})
                                },
                            )
                            put(
                                "vibrato",
                                buildJsonObject {
                                    put("start", 0.0)
                                    put("end", 0.0)
                                    put("amp", 0)
                                    put("freq", 0.0)
                                    put("phase", 0.0)
                                    put("offset", 0)
                                    put(
                                        "points",
                                        buildJsonObject {
                                            put("amp", buildJsonArray {})
                                            put("freq", buildJsonArray {})
                                        },
                                    )
                                },
                            )
                            put("workspace", buildJsonObject {})
                        }
                    }
                val params =
                    buildJsonObject {
                        if (exportPitch && absolutePitch != null) {
                            val parameter = exportPitchParam(absolutePitch, origin)
                            if (parameter != null) put("pitch", parameter)
                        }
                    }
                val maxEnd =
                    (sourceNotes.maxOfOrNull { it.tickOff } ?: 0L).coerceAtLeast(0).coerceAtMost(Int.MAX_VALUE.toLong())
                val pitchEnd =
                    absolutePitch.orEmpty().filter { it.second != null }.maxOfOrNull { it.first } ?: 0L
                val clipLen = maxOf(maxEnd, pitchEnd).coerceAtMost(Int.MAX_VALUE.toLong())
                buildJsonObject {
                    put("name", track.name)
                    put(
                        "control",
                        buildJsonObject {
                            put("gain", 0.0)
                            put("mute", false)
                            put("pan", 0.0)
                            put("solo", false)
                        },
                    )
                    put(
                        "clips",
                        buildJsonArray {
                            add(
                                buildJsonObject {
                                    put("type", "singing")
                                    put("name", track.name)
                                    put(
                                        "time",
                                        buildJsonObject {
                                            put("clipLen", clipLen)
                                            put("clipStart", clipStartField)
                                            put("length", 0)
                                            put("pos", 0)
                                        },
                                    )
                                    put(
                                        "control",
                                        buildJsonObject {
                                            put("gain", 0.0)
                                            put("mute", false)
                                            put("pan", 0.0)
                                        },
                                    )
                                    put("notes", buildJsonArray { notes.forEach { add(it) } })
                                    put("params", params)
                                    put("sources", kotlinx.serialization.json.JsonNull)
                                    put("workspace", buildJsonObject {})
                                },
                            )
                        },
                    )
                    put("workspace", buildJsonObject {})
                }
            }
        val root =
            buildJsonObject {
                put("version", "1.0.0")
                put(
                    "content",
                    buildJsonObject {
                        put(
                            "global",
                            buildJsonObject {
                                put("author", "")
                                put("centShift", 0)
                                put("editorId", "libresvip")
                                put("editorName", "LibreSVIP")
                                put("name", "")
                            },
                        )
                        put(
                            "master",
                            buildJsonObject {
                                put(
                                    "control",
                                    buildJsonObject {
                                        put("gain", 0)
                                        put("mute", false)
                                        put("pan", 0.0)
                                    },
                                )
                            },
                        )
                        put(
                            "timeline",
                            buildJsonObject {
                                put("labels", buildJsonArray {})
                                put(
                                    "tempos",
                                    buildJsonArray {
                                        tempos.forEach { tempo ->
                                            add(
                                                buildJsonObject {
                                                    put("pos", tempo.tickPosition)
                                                    put("value", tempo.bpm)
                                                },
                                            )
                                        }
                                    },
                                )
                                put(
                                    "timeSignatures",
                                    buildJsonArray {
                                        finalTimeSignatures.forEach { signature ->
                                            add(
                                                buildJsonObject {
                                                    put("index", signature.measurePosition)
                                                    put("numerator", signature.numerator)
                                                    put("denominator", signature.denominator)
                                                },
                                            )
                                        }
                                    },
                                )
                            },
                        )
                        put("tracks", buildJsonArray { tracks.forEach { add(it) } })
                        put("workspace", buildJsonObject {})
                    },
                )
            }
        val content = json.encodeToString(JsonElement.serializer(), root).encodeToByteArray()
        val compressed = Zstd.compress(Uint8Array(Array(content.size) { content[it] }))
        val blob = Blob(arrayOf(compressed), BlobPropertyBag("application/octet-stream"))
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Dspx.getFileName(project.name), notifications)
    }

    private fun exportPitchParam(
        points: List<Pair<Long, Double?>>,
        origin: Int,
    ): JsonObject? {
        val curves = mutableListOf<JsonObject>()
        var segment = mutableListOf<Pair<Long, Double>>()

        fun flush() {
            if (segment.isEmpty()) return
            val pointsMap = linkedMapOf<Long, Double>()
            segment.forEach { (x, y) -> pointsMap[x] = y }
            val sorted = pointsMap.toList().sortedBy { it.first }
            val relativeStart = sorted.first().first - origin
            val relativeEnd = sorted.last().first - origin
            val start = ceilToInterval(relativeStart.toInt())
            val end = floorToInterval(relativeEnd.toInt())
            val values = mutableListOf<Int>()
            var sampleStart = start
            if (start > end) {
                val sample = roundToInterval(relativeStart.toInt())
                values.add(pitchCentsToStored(sorted.first().second))
                sampleStart = sample
            } else {
                var position = start
                while (position <= end) {
                    val value = linearValue(sorted, position.toLong() + origin)
                    if (value != null) {
                        values.add(pitchCentsToStored(value))
                    }
                    position += SAMPLE_INTERVAL
                }
            }
            if (values.isNotEmpty()) {
                curves.add(
                    buildJsonObject {
                        put("type", "free")
                        put("start", sampleStart)
                        put("step", SAMPLE_INTERVAL)
                        put(
                            "values",
                            buildJsonArray {
                                values.forEach { add(JsonPrimitive(it)) }
                            },
                        )
                    },
                )
            }
            segment = mutableListOf()
        }
        for ((x, y) in points) {
            if (y == null) {
                flush()
            } else {
                segment.add(x to y)
            }
        }
        flush()
        if (curves.isEmpty()) return null
        return buildJsonObject {
            put("edited", buildJsonArray { curves.forEach { add(it) } })
            put("transform", buildJsonArray {})
            put("original", buildJsonArray {})
        }
    }

    private fun roundToInterval(value: Int): Int = (value / SAMPLE_INTERVAL.toDouble()).roundToInt() * SAMPLE_INTERVAL

    private fun pitchCentsToStored(value: Double): Int {
        val midi = value.coerceIn(0.0, 128.0)
        return (midi * PARAM_VALUE_SCALE / PITCH_MAX).roundToInt()
    }

    private fun linearValue(
        points: List<Pair<Long, Double>>,
        position: Long,
    ): Double? {
        if (points.isEmpty()) return null
        val exact = points.firstOrNull { it.first == position }
        if (exact != null) return exact.second
        if (position < points.first().first || position > points.last().first) return null
        val rightIndex = points.indexOfFirst { it.first > position }
        if (rightIndex <= 0) return null
        val left = points[rightIndex - 1]
        val right = points[rightIndex]
        val ratio = (position - left.first).toDouble() / (right.first - left.first)
        return left.second + (right.second - left.second) * ratio
    }
}
