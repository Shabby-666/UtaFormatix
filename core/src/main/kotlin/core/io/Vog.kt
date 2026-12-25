package core.io

import core.exception.IllegalFileException
import core.external.JsZip
import core.external.JsZipOption
import core.model.DEFAULT_KEY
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
import core.util.readAsArrayBuffer
import core.util.runCatchingCancellable
import kotlinx.coroutines.await
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.w3c.files.Blob
import org.w3c.files.File

/**
 * Vogen project file (.vog), ported from LibreSVIP's `vog` plugin.
 * The file is a zip archive containing a `chart.json`.
 */
object Vog {
    private const val PROJECT_ENTRY_NAME = "chart.json"
    private const val DEFAULT_TRACK_NAME = "Track"
    private const val DEFAULT_TIME_SIGNATURE = "4/4"

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

    @Serializable
    private data class VogenNote(
        val pitch: Int? = null,
        val lyric: String? = null,
        val rom: String? = null,
        val on: Long? = null,
        val dur: Long? = null,
    )

    @Serializable
    private data class VogenTrack(
        val name: String? = null,
        val singerId: String? = null,
        val romScheme: String = "",
        val notes: List<VogenNote> = listOf(),
    )

    @Serializable
    private data class VogenProject(
        val timeSig0: String,
        val bpm0: Double,
        val accomOffset: Long = 0,
        val utts: List<VogenTrack> = listOf(),
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val zip =
            runCatchingCancellable { JsZip().loadAsync(file.readAsArrayBuffer()).await() }
                .getOrElse { throw IllegalFileException.IllegalVogFile() }
        val entry = zip.file(PROJECT_ENTRY_NAME) ?: throw IllegalFileException.IllegalVogFile()
        val text =
            runCatchingCancellable { entry.async("string").await() as String }
                .getOrElse { throw IllegalFileException.IllegalVogFile() }
        val vogenProject =
            runCatchingCancellable { json.decodeFromString(VogenProject.serializer(), text) }
                .getOrElse { throw IllegalFileException.IllegalVogFile() }
        val timeSignature =
            vogenProject.timeSig0.split("/").let {
                val numerator = it.getOrNull(0)?.trim()?.toIntOrNull() ?: return@let TimeSignature.default
                val denominator = it.getOrNull(1)?.trim()?.toIntOrNull() ?: return@let TimeSignature.default
                TimeSignature(0, numerator, denominator)
            }
        return Project(
            format = Format.Vog,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks =
                vogenProject.utts.mapIndexed { index, utt ->
                    Track(
                        id = index,
                        name = utt.name ?: "$DEFAULT_TRACK_NAME ${index + 1}",
                        notes =
                            utt.notes.mapIndexed { noteIndex, note ->
                                val tickOn = note.on ?: 0
                                Note(
                                    id = noteIndex,
                                    key = note.pitch ?: DEFAULT_KEY,
                                    lyric = note.lyric ?: DEFAULT_LYRIC,
                                    tickOn = tickOn,
                                    tickOff = tickOn + (note.dur ?: 0),
                                )
                            },
                    )
                },
            timeSignatures = listOf(timeSignature),
            tempos = listOf(Tempo(0, vogenProject.bpm0)),
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    suspend fun generate(
        project: Project,
        tempo: Double = core.model.DEFAULT_BPM,
    ): ExportResult {
        // Vogen supports a single tempo only, so a project with tempo changes is reset to a
        // constant tempo before generation.
        val target = project.takeUnless { it.tempos.size == 1 }?.resetTimeAxis(tempo) ?: project
        val vogenProject =
            VogenProject(
                timeSig0 =
                    target.timeSignatures.firstOrNull()?.let { "${it.numerator}/${it.denominator}" }
                        ?: DEFAULT_TIME_SIGNATURE,
                bpm0 = target.tempos.firstOrNull()?.bpm ?: core.model.DEFAULT_BPM,
                utts =
                    target.tracks.map { track ->
                        VogenTrack(
                            name = track.name,
                            notes =
                                track.notes.map {
                                    VogenNote(
                                        pitch = it.key,
                                        lyric = it.lyric,
                                        rom = it.phoneme,
                                        on = it.tickOn,
                                        dur = it.length,
                                    )
                                },
                        )
                    },
            )
        val zip = JsZip()
        zip.file(PROJECT_ENTRY_NAME, json.encodeToString(VogenProject.serializer(), vogenProject))
        val option =
            JsZipOption().also {
                it.type = "blob"
                it.mimeType = "application/octet-stream"
            }
        val blob = zip.generateAsync(option).await() as Blob
        return ExportResult(blob, Format.Vog.getFileName(project.name), listOf())
    }
}
