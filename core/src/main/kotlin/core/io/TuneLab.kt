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
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import org.khronos.webgl.Uint8Array
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.ceil

/**
 * TuneLab project file (.tlpx), ported from LibreSVIP's `tlpx` plugin.
 * The file is a CBOR-encoded map.
 */
object TuneLab {
    private fun value(value: Long) = CborValue.CborInt(value)

    private fun value(value: Double) = CborValue.CborFloat(value)

    private fun map(vararg entries: Pair<String, CborValue>) =
        CborValue.CborMap(entries.map { (key, entryValue) -> CborValue.CborText(key) to entryValue })

    private fun list(items: List<CborValue>) = CborValue.CborArray(items)

    private fun text(value: String) = CborValue.CborText(value)

    private fun bool(value: Boolean) = CborValue.CborBool(value)

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val buffer = file.readAsArrayBuffer()
        val root =
            runCatching { Cbor.decode(Uint8Array(buffer)) as? CborValue.CborMap }
                .getOrNull() ?: throw IllegalFileException.IllegalTlpxFile()
        val timeSignatures =
            (root.array("timeSignatures") ?: listOf())
                .mapNotNull { it as? CborValue.CborMap }
                .map {
                    TimeSignature(
                        measurePosition = it.int("barIndex")?.toInt() ?: 0,
                        numerator = it.int("numerator")?.toInt() ?: 4,
                        denominator = it.int("denominator")?.toInt() ?: 4,
                    )
                }.ifEmpty { listOf(TimeSignature.default) }
        val firstBarLength = timeSignatures.first().ticksInMeasure.toLong()
        val tempos =
            (root.array("tempos") ?: listOf())
                .mapNotNull { it as? CborValue.CborMap }
                .mapIndexed { index, tempo ->
                    Tempo(
                        tickPosition =
                            ((tempo.int("pos") ?: 0L) + if (index == 0) 0L else firstBarLength),
                        bpm = tempo.double("bpm") ?: DEFAULT_BPM,
                    )
                }.ifEmpty { listOf(Tempo.default) }
        val transformer = tempos.toTickTimeTransformer()
        val tracks =
            (root.array("tracks") ?: listOf())
                .mapNotNull { it as? CborValue.CborMap }
                .mapIndexedNotNull { trackIndex, track ->
                    val trackName = track.text("name") ?: "Track ${trackIndex + 1}"
                    val allNotes = mutableListOf<Note>()
                    val pitchData = mutableListOf<Pair<Long, Double?>>()
                    var hasPitch = false
                    for (part in track.array("parts").orEmpty().mapNotNull { it as? CborValue.CborMap }) {
                        if (part.text("type") != "midi") continue
                        val offset = (part.double("pos") ?: 0.0).toLong()
                        val rawNotes =
                            (part.array("notes") ?: listOf())
                                .mapNotNull { it as? CborValue.CborMap }
                                .mapNotNull { note ->
                                    val pos = (note.double("pos") ?: return@mapNotNull null).toLong()
                                    val dur = (note.double("dur") ?: return@mapNotNull null).toLong()
                                    val pitch = note.int("pitch")?.toInt() ?: return@mapNotNull null
                                    RawNote(
                                        pos = pos,
                                        dur = dur,
                                        pitch = pitch,
                                        lyric = note.text("lyric") ?: "a",
                                        pronunciation = note.text("pronunciation"),
                                    )
                                }
                        val notes = parseNotes(rawNotes, offset)
                        allNotes.addAll(notes)
                        for (pitchPart in part.array("pitch").orEmpty()) {
                            val values =
                                when (pitchPart) {
                                    is CborValue.CborArray ->
                                        pitchPart.items.mapNotNull {
                                            when (it) {
                                                is CborValue.CborInt -> it.value.toDouble()
                                                is CborValue.CborFloat -> it.value
                                                else -> null
                                            }
                                        }
                                    else -> listOf()
                                }
                            if (values.size < 4) continue
                            val anchors =
                                values.chunked(2).mapNotNull {
                                    if (it.size == 2) it[0].toLong() to it[1] else null
                                }
                            if (anchors.size < 2) continue
                            if (!hasPitch) {
                                pitchData.add(0L to null)
                                hasPitch = true
                            }
                            val start = anchors.first().first + offset
                            val end = anchors.last().first + offset
                            var tick = start
                            while (tick <= end) {
                                val relative = tick - offset
                                val pitchValue = interpolate(anchors, relative.toDouble())
                                pitchData.add(tick to pitchValue)
                                tick += 5
                            }
                            pitchData.add((end + 5) to null)
                        }
                    }
                    if (allNotes.isEmpty() && !hasPitch) {
                        null
                    } else {
                        Track(
                            id = trackIndex,
                            name = trackName,
                            notes = allNotes,
                            pitch =
                                pitchData.takeIf { it.isNotEmpty() }?.let {
                                    Pitch(it, isAbsolute = true)
                                },
                        )
                    }
                }
        return Project(
            format = Format.Tlpx,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = timeSignatures.first().measurePosition,
            importWarnings = listOf(),
        )
    }

    private data class RawNote(
        val pos: Long,
        val dur: Long,
        val pitch: Int,
        val lyric: String,
        val pronunciation: String?,
    )

    private fun parseNotes(
        notes: List<RawNote>,
        offset: Long,
    ): List<Note> {
        if (notes.isEmpty()) return listOf()
        val result = mutableListOf<Note>()
        var nextPos: Long? = null
        for (raw in notes.reversed()) {
            var duration = raw.dur
            if (nextPos != null) {
                val distance = nextPos - raw.pos
                if (distance < duration) duration = distance
            }
            if (duration > 0) {
                result.add(
                    0,
                    Note(
                        id = 0,
                        key = raw.pitch,
                        lyric = raw.lyric,
                        tickOn = raw.pos + offset,
                        tickOff = raw.pos + offset + duration,
                        phoneme = raw.pronunciation,
                    ),
                )
            }
            nextPos = raw.pos
        }
        return result.mapIndexed { index, note -> note.copy(id = index) }
    }

    private fun interpolate(
        anchors: List<Pair<Long, Double>>,
        position: Double,
    ): Double {
        if (position <= anchors.first().first) return anchors.first().second
        if (position >= anchors.last().first) return anchors.last().second
        val index =
            anchors.indexOfLast { it.first <= position }.coerceIn(0, anchors.size - 2)
        val (leftX, leftY) = anchors[index]
        val (rightX, rightY) = anchors[index + 1]
        if (rightX == leftX) return leftY
        val ratio = (position - leftX) / (rightX - leftX)
        return leftY + (rightY - leftY) * ratio
    }

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig> = listOf(),
        version: Int = 1,
    ): ExportResult {
        val firstBarLength =
            project.timeSignatures
                .firstOrNull()
                ?.ticksInMeasure
                ?.toLong() ?: 1920L
        val tempos = generateTempos(project.tempos, firstBarLength)
        val timeSignatures = project.timeSignatures.ifEmpty { listOf(TimeSignature.default) }
        val exportPitch = features.contains(core.model.Feature.ConvertPitch)
        val tracks =
            project.tracks.map { track ->
                val notes =
                    list(
                        track.notes.map { note ->
                            map(
                                "pos" to value(note.tickOn.toDouble()),
                                "dur" to value(note.length.toDouble()),
                                "pitch" to value(note.key.toLong()),
                                "lyric" to text(note.lyric),
                                "phonemes" to list(listOf()),
                                "properties" to map(),
                            )
                        },
                    )
                val endTick = track.notes.lastOrNull()?.tickOff ?: 0L
                val endOffset =
                    if (firstBarLength > 0) {
                        ceil(endTick.toDouble() / firstBarLength).toLong() * firstBarLength
                    } else {
                        endTick
                    }
                val partEntries =
                    mutableMapOf<String, CborValue>(
                        "type" to text("midi"),
                        "name" to text(track.name),
                        "pos" to value(0.0),
                        "startOffset" to value(0.0),
                        "endOffset" to value(endOffset.toDouble()),
                        "gain" to value(0.0),
                        "properties" to map(),
                        "notes" to notes,
                        "automations" to map(),
                        "vibratos" to list(listOf()),
                    )
                val pitchParts =
                    if (exportPitch) {
                        generatePitch(track, project) ?: listOf()
                    } else {
                        listOf()
                    }
                if (version == 0) {
                    partEntries.remove("startOffset")
                    partEntries.remove("endOffset")
                    partEntries["dur"] = value(endOffset.toDouble())
                }
                partEntries["pitch"] = list(pitchParts)
                val part = CborValue.CborMap(partEntries.map { (k, v) -> text(k) to v })
                map(
                    "name" to text(track.name),
                    "gain" to value(0.0),
                    "pan" to value(0.0),
                    "mute" to bool(false),
                    "solo" to bool(false),
                    "color" to text(""),
                    "asRefer" to bool(false),
                    "parts" to list(listOf(part)),
                    "exportEnabled" to bool(false),
                    "exportChannels" to value(1),
                )
            }
        val root =
            map(
                "version" to value(version.toLong()),
                "tempos" to
                    list(
                        tempos.map {
                            map(
                                "pos" to value(it.tickPosition.toDouble()),
                                "bpm" to value(it.bpm),
                            )
                        },
                    ),
                "timeSignatures" to
                    list(
                        timeSignatures.map {
                            map(
                                "numerator" to value(it.numerator.toLong()),
                                "denominator" to value(it.denominator.toLong()),
                                "barIndex" to value(it.measurePosition.toLong()),
                            )
                        },
                    ),
                "tracks" to list(tracks),
                "editorInfo" to map("playheadPos" to value(0.0)),
                "exportConfig" to
                    map(
                        "exportPath" to text(""),
                        "fileName" to text(""),
                        "sampleRate" to value(44100),
                        "bitDepth" to value(16),
                        "masterExportChannels" to value(2),
                        "masterExportEnabled" to bool(true),
                    ),
            )
        val bytes = Cbor.encode(root)
        val blob = Blob(arrayOf(bytes), BlobPropertyBag("application/octet-stream"))
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Tlpx.getFileName(project.name), notifications)
    }

    private fun generateTempos(
        source: List<Tempo>,
        firstBarLength: Long,
    ): List<Tempo> {
        val skipped =
            source
                .filter { it.tickPosition >= firstBarLength }
                .map { it.copy(tickPosition = it.tickPosition - firstBarLength) }
                .toMutableList()
        if (skipped.isEmpty() || skipped.first().tickPosition > 0) {
            val previous =
                source.lastOrNull { it.tickPosition <= firstBarLength }
                    ?: Tempo.default
            skipped.add(0, previous.copy(tickPosition = 0))
        }
        return skipped
    }

    private fun generatePitch(
        track: Track,
        project: Project,
    ): List<CborValue>? {
        val points = track.pitch?.getAbsoluteData(track.notes) ?: return null
        if (points.none { it.second != null }) return null
        val result = mutableListOf<CborValue>()
        var current = mutableListOf<CborValue>()
        for ((x, y) in points) {
            if (y == null) {
                if (current.isNotEmpty()) {
                    result.add(list(current))
                    current = mutableListOf()
                }
            } else {
                current.add(value(x.toDouble()))
                current.add(value(y))
            }
        }
        if (current.isNotEmpty()) result.add(list(current))
        return result.takeIf { it.isNotEmpty() }
    }
}
