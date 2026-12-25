package core.io

import core.exception.IllegalFileException
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.Serializable
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlinx.serialization.json.Json as KxJson

/**
 * OpenSVIP-style generic JSON project representation.
 * Serializes the UtaFormatix project model in a portable, human-readable JSON document.
 */
object Json {
    private val json =
        KxJson {
            prettyPrint = true
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class JsonPitchPoint(
        val x: Long,
        val y: Double? = null,
    )

    @Serializable
    private data class JsonPitch(
        val data: List<JsonPitchPoint> = listOf(),
        val isAbsolute: Boolean = false,
    )

    @Serializable
    private data class JsonNote(
        val id: Int,
        val key: Int,
        val lyric: String,
        val tickOn: Long,
        val tickOff: Long,
        val phoneme: String? = null,
    )

    @Serializable
    private data class JsonTrack(
        val id: Int,
        val name: String,
        val notes: List<JsonNote> = listOf(),
        val pitch: JsonPitch? = null,
    )

    @Serializable
    private data class JsonTempo(
        val tickPosition: Long,
        val bpm: Double,
    )

    @Serializable
    private data class JsonTimeSignature(
        val measurePosition: Int,
        val numerator: Int,
        val denominator: Int,
    )

    @Serializable
    private data class JsonProject(
        val name: String,
        val tracks: List<JsonTrack> = listOf(),
        val timeSignatures: List<JsonTimeSignature> = listOf(),
        val tempos: List<JsonTempo> = listOf(),
        val measurePrefix: Int = 0,
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val text = file.readText()
        val source =
            runCatching { json.decodeFromString(JsonProject.serializer(), text) }
                .getOrElse { throw IllegalFileException.IllegalJsonFile() }
        return Project(
            format = Format.Json,
            inputFiles = listOf(file),
            name = source.name.ifEmpty { file.nameWithoutExtension },
            tracks =
                source.tracks.mapIndexed { index, track ->
                    Track(
                        id = track.id.takeIf { index == track.id } ?: index,
                        name = track.name,
                        notes =
                            track.notes.map { note ->
                                Note(
                                    id = note.id,
                                    key = note.key,
                                    lyric = note.lyric,
                                    tickOn = note.tickOn,
                                    tickOff = note.tickOff,
                                    phoneme = note.phoneme,
                                )
                            },
                        pitch =
                            track.pitch?.let { pitch ->
                                Pitch(
                                    data = pitch.data.map { it.x to it.y },
                                    isAbsolute = pitch.isAbsolute,
                                )
                            },
                    )
                },
            timeSignatures =
                source.timeSignatures
                    .map { TimeSignature(it.measurePosition, it.numerator, it.denominator) }
                    .ifEmpty { listOf(TimeSignature.default) },
            tempos =
                source.tempos
                    .map { Tempo(it.tickPosition, it.bpm) }
                    .ifEmpty { listOf(Tempo.default) },
            measurePrefix = source.measurePrefix,
            importWarnings = listOf(),
        )
    }

    suspend fun generate(
        project: Project,
        features: List<core.model.FeatureConfig> = listOf(),
    ): ExportResult {
        val input =
            JsonProject(
                name = project.name,
                tracks =
                    project.tracks.map { track ->
                        JsonTrack(
                            id = track.id,
                            name = track.name,
                            notes =
                                track.notes.map {
                                    JsonNote(
                                        id = it.id,
                                        key = it.key,
                                        lyric = it.lyric,
                                        tickOn = it.tickOn,
                                        tickOff = it.tickOff,
                                        phoneme = it.phoneme,
                                    )
                                },
                            pitch =
                                track.pitch?.let { pitch ->
                                    JsonPitch(
                                        data = pitch.data.map { (x, y) -> JsonPitchPoint(x, y) },
                                        isAbsolute = pitch.isAbsolute,
                                    )
                                },
                        )
                    },
                timeSignatures =
                    project.timeSignatures.map {
                        JsonTimeSignature(it.measurePosition, it.numerator, it.denominator)
                    },
                tempos = project.tempos.map { JsonTempo(it.tickPosition, it.bpm) },
                measurePrefix = project.measurePrefix,
            )
        val content = json.encodeToString(JsonProject.serializer(), input)
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Json.getFileName(project.name), listOf())
    }
}
