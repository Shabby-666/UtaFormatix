package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.DEFAULT_LYRIC
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.resetTimeAxis
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToLong

/**
 * Yuan77 project file (.y77), ported from LibreSVIP's `y77` plugin.
 *
 * The tick unit of this format is 1/16 of the internal one: positions are stored divided by 30.
 */
object Y77 {
    private const val TICK_RATE = 30L
    private const val DEFAULT_TRACK_NAME = "元七七"
    private const val KEY_SUM = 88
    private const val BARS = 100
    private const val VERSION = 10001

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class Y77Note(
        val py: String = "",
        @kotlinx.serialization.SerialName("len") val length: Long = 0,
        val start: Long = 0,
        val lyric: String = "",
        val pitch: Int = 0,
        val pbs: Int = 0,
        val pit: List<Double> = listOf(),
    )

    @Serializable
    private data class Y77Project(
        val bpm: Double = DEFAULT_BPM,
        val bars: Int = 0,
        val notes: List<Y77Note> = listOf(),
        val nnote: Int = 0,
        val bbar: Int = 4,
        val v: Int = VERSION,
        val bbeat: Int = 4,
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val text = file.readText()
        val y77Project =
            runCatching { json.decodeFromString(Y77Project.serializer(), text) }
                .getOrElse { throw IllegalFileException.IllegalY77File() }
        return Project(
            format = Format.Y77,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks =
                listOf(
                    Track(
                        id = 0,
                        name = DEFAULT_TRACK_NAME,
                        notes =
                            y77Project.notes.mapIndexed { index, note ->
                                Note(
                                    id = index,
                                    key = KEY_SUM - note.pitch,
                                    lyric = note.lyric.ifEmpty { DEFAULT_LYRIC },
                                    tickOn = note.start * TICK_RATE,
                                    tickOff = (note.start + note.length) * TICK_RATE,
                                )
                            },
                    ),
                ),
            timeSignatures = listOf(TimeSignature(0, y77Project.bbar, y77Project.bbeat)),
            tempos = listOf(Tempo(0, y77Project.bpm)),
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    suspend fun generate(
        project: Project,
        tempo: Double = DEFAULT_BPM,
    ): ExportResult {
        // This format supports a single tempo only.
        val target = project.takeUnless { it.tempos.size == 1 }?.resetTimeAxis(tempo) ?: project
        val track = target.tracks.firstOrNull { it.notes.isNotEmpty() } ?: target.tracks.firstOrNull()
        val notes =
            track?.notes.orEmpty().map {
                Y77Note(
                    start = (it.tickOn.toDouble() / TICK_RATE).roundToLong(),
                    length = (it.length.toDouble() / TICK_RATE).roundToLong(),
                    lyric = it.lyric,
                    pitch = KEY_SUM - it.key,
                )
            }
        val timeSignature = target.timeSignatures.firstOrNull() ?: TimeSignature.default
        val y77Project =
            Y77Project(
                bpm = target.tempos.firstOrNull()?.bpm ?: DEFAULT_BPM,
                bars = BARS,
                notes = notes,
                nnote = notes.size,
                bbar = timeSignature.numerator,
                bbeat = timeSignature.denominator,
            )
        val content = json.encodeToString(Y77Project.serializer(), y77Project)
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Y77.getFileName(project.name), listOf())
    }
}
