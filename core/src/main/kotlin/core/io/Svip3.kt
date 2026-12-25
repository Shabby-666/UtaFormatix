package core.io

import core.exception.IllegalFileException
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
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToInt

/**
 * Netease Cloud Music XStudio project file (.svip3), ported from LibreSVIP's `svip3` plugin.
 * The container is a protobuf-encoded Svip3Project message.
 */
object Svip3 {
    private const val DEFAULT_SINGER_ID = "7d0c0cfc-00b3-4dca-b7b0-d20b634b531a"
    private const val TYPE_URL_BASE = "type.googleapis.com/"
    private const val SINGING_TRACK_URL = "${TYPE_URL_BASE}xstudio.proto.SingingTrack"
    private const val AUDIO_TRACK_URL = "${TYPE_URL_BASE}xstudio.proto.AudioTrack"

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val bytes = Uint8Array(file.readAsArrayBuffer())
        val root =
            runCatching { bytes.toPbMessage() }
                .getOrElse { throw IllegalFileException.IllegalSvip3File() }
        val timeSignatures =
            root
                .messages(5)
                .map { beat ->
                    val beatSize = beat.messages(2).firstOrNull()
                    TimeSignature(
                        measurePosition = beat.int(1),
                        numerator = beatSize?.int(1) ?: 4,
                        denominator = beatSize?.int(2) ?: 4,
                    )
                }.ifEmpty { listOf(TimeSignature.default) }
        val firstBarLength = barLength(timeSignatures.first())
        val tempos =
            shiftTempos(
                root.messages(4).map { Tempo(it.int(1).toLong(), it.int(2) / 100.0) },
                firstBarLength,
            ).ifEmpty { listOf(Tempo.default) }
        val tracks =
            root.messages(6).mapNotNull { container ->
                when (container.string(1)) {
                    SINGING_TRACK_URL -> parseSingingTrack(container.bytes(2)?.toPbMessage() ?: return@mapNotNull null)
                    AUDIO_TRACK_URL -> null
                    else -> null
                }
            }
        return Project(
            format = Format.Svip3,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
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

    private fun parseSingingTrack(track: PbMessage): Track {
        val patterns = track.messages(8).sortedBy { it.int(3) + it.int(5) }
        val notes = mutableListOf<Note>()
        val pitch = mutableListOf<Pair<Long, Double?>>()
        for (pattern in patterns) {
            val offset = pattern.int(3).toLong()
            val left = pattern.int(5).toLong() + offset
            val right = left + pattern.int(6).toLong()
            for (note in pattern.messages(8)) {
                val startPos = note.int(1).toLong() + offset
                val length = note.int(2).toLong()
                if (startPos < left || startPos > right - length) continue
                notes.add(
                    Note(
                        id = notes.size,
                        key = note.int(3),
                        lyric = note.string(4),
                        tickOn = startPos,
                        tickOff = startPos + length,
                        phoneme = note.string(5).ifEmpty { null },
                    ),
                )
            }
            val nodes = pattern.messages(9)
            if (nodes.isNotEmpty()) {
                if (pitch.isEmpty()) pitch.add(0L to null)
                for (node in nodes) {
                    val pos = node.long(1)
                    val value = node.float(2).toDouble()
                    pitch.add(pos to (value - 0.5).takeIf { value >= 0.0 })
                }
                pitch.add((nodes.last().long(1) + 1) to null)
            }
        }
        return Track(
            id = 0,
            name = track.string(4),
            notes = notes.sortedBy { it.tickOn }.mapIndexed { index, note -> note.copy(id = index) },
            pitch = Pitch(pitch, isAbsolute = false).takeIf { pitch.any { it.second != null } },
        )
    }

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig> = listOf(),
    ): ExportResult {
        val firstBarLength = barLength(project.timeSignatures.firstOrNull() ?: TimeSignature.default)
        val exportPitch = features.contains(core.model.Feature.ConvertPitch)
        val bytes =
            pbEncode {
                string(2, "0.0.1")
                int(
                    3,
                    (project.tracks.maxOfOrNull { t -> t.notes.maxOfOrNull { it.tickOff } ?: 0L } ?: 0L)
                        .toInt() + firstBarLength.toInt(),
                )
                skipTempos(project.tempos, firstBarLength).forEach { tempo ->
                    message(4) {
                        int(1, tempo.tickPosition.toInt())
                        int(2, (tempo.bpm * 100).roundToInt())
                    }
                }
                val timeSignatures = project.timeSignatures.ifEmpty { listOf(TimeSignature.default) }
                timeSignatures.forEach { signature ->
                    message(5) {
                        int(1, signature.measurePosition)
                        message(2) {
                            int(1, signature.numerator)
                            int(2, signature.denominator)
                        }
                    }
                }
                project.tracks.forEach { track ->
                    message(6) {
                        string(1, SINGING_TRACK_URL)
                        bytes(2, generateSingingTrack(track, firstBarLength, exportPitch))
                    }
                }
            }
        val blob = Blob(arrayOf(bytes), BlobPropertyBag("application/octet-stream"))
        val notifications =
            if (exportPitch) listOf(ExportNotification.PitchDataExported) else listOf()
        return ExportResult(blob, Format.Svip3.getFileName(project.name), notifications)
    }

    private fun generateSingingTrack(
        track: Track,
        firstBarLength: Long,
        exportPitch: Boolean,
    ): ByteArray {
        val source =
            pbEncode {
                float(1, 0f)
                string(4, track.name)
                int(7, 2)
                string(9, DEFAULT_SINGER_ID)
                message(8) {
                    string(1, track.name)
                    int(2, 2)
                    int(3, 0)
                    int(4, 0)
                    int(5, 0)
                    val lastEnd = track.notes.maxOfOrNull { it.tickOff } ?: 0L
                    val duration = (lastEnd + firstBarLength).toInt()
                    int(6, duration)
                    track.notes.forEach { note ->
                        message(8) {
                            int(1, note.tickOn.toInt())
                            int(2, note.length.toInt())
                            int(3, note.key)
                            string(4, note.lyric)
                            string(5, note.phoneme ?: note.lyric)
                        }
                    }
                    if (exportPitch) {
                        val relative = track.pitch?.getRelativeData(track.notes).orEmpty()
                        var previous: Long? = null
                        var started = false
                        for ((x, y) in relative) {
                            if (x == previous) continue
                            if (!started) {
                                message(9) {
                                    long(1, x)
                                    float(2, -1f)
                                }
                                started = true
                            }
                            message(9) {
                                long(1, x)
                                float(2, (y + 0.5).toFloat())
                            }
                            previous = x
                        }
                        if (started) {
                            message(9) {
                                long(1, previous ?: 0L)
                                float(2, -1f)
                            }
                        }
                    }
                }
            }
        return ByteArray(source.length) { source[it] }
    }
}
