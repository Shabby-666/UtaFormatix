package core.io

import core.exception.IllegalFileException
import core.external.generateUUID
import core.model.DEFAULT_LYRIC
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
import core.process.pitch.TickTimeTransformer
import core.process.pitch.getAbsoluteData
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * VOICEVOX project file (.vvproj), ported from LibreSVIP's `vvproj` plugin.
 */
object Vvproj {
    private const val DEFAULT_ENGINE_ID = "074fc39e-678b-4c13-8916-ffca8d505d1d"
    private const val DEFAULT_STYLE_ID = 3002
    private const val PITCH_SAMPLE_SECS = 4.0 / 375
    private const val A4_KEY = 69.0
    private const val A4_FREQUENCY = 440.0

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
        }

    @Serializable
    private data class VvSinger(
        @SerialName("engineId") val engineId: String = DEFAULT_ENGINE_ID,
        @SerialName("styleId") val styleId: Int = DEFAULT_STYLE_ID,
    )

    @Serializable
    private data class VvNote(
        val id: String = "",
        val position: Long = 0,
        val duration: Long = 0,
        @SerialName("noteNumber") val noteNumber: Int = 0,
        val lyric: String = "",
    )

    @Serializable
    private data class VvTrack(
        val name: String = "",
        val singer: VvSinger = VvSinger(),
        @SerialName("keyRangeAdjustment") val keyRangeAdjustment: Int = 0,
        @SerialName("volumeRangeAdjustment") val volumeRangeAdjustment: Int = 0,
        val notes: List<VvNote> = listOf(),
        @SerialName("pitchEditData") val pitchEditData: List<Double> = listOf(),
        val solo: Boolean = false,
        val mute: Boolean = false,
        val gain: Double = 1.0,
        val pan: Double = 0.0,
    )

    @Serializable
    private data class VvTempo(
        val position: Long = 0,
        val bpm: Int = 120,
    )

    @Serializable
    private data class VvTimeSignature(
        @SerialName("measureNumber") val measureNumber: Int = 1,
        val beats: Int = 4,
        @SerialName("beatType") val beatType: Int = 4,
    )

    @Serializable
    private data class VvSong(
        val tpqn: Int = TICKS_IN_BEAT,
        val tempos: List<VvTempo> = listOf(),
        @SerialName("timeSignatures") val timeSignatures: List<VvTimeSignature> = listOf(),
        val tracks: Map<String, VvTrack> = mapOf(),
        @SerialName("trackOrder") val trackOrder: List<String> = listOf(),
    )

    @Serializable
    private data class VvTalk(
        @SerialName("audioKeys") val audioKeys: List<String> = listOf(),
        @SerialName("audioItems") val audioItems: JsonObject = JsonObject(mapOf()),
    )

    @Serializable
    private data class VvProject(
        @SerialName("appVersion") val appVersion: String = "0.21.1",
        val talk: VvTalk = VvTalk(),
        val song: VvSong = VvSong(),
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val text = file.readText()
        val vvProject =
            runCatching { json.decodeFromString(VvProject.serializer(), text) }
                .getOrElse { throw IllegalFileException.IllegalVvprojFile() }
        // The tick unit of this format is a quarter note (tpqn), while ours is 480 per quarter note.
        val tickRate = TICKS_IN_BEAT.toDouble() / vvProject.song.tpqn.coerceAtLeast(1)
        val timeSignatures =
            vvProject.song.timeSignatures
                .map {
                    TimeSignature(
                        measurePosition = (it.measureNumber - 1).coerceAtLeast(0),
                        numerator = it.beats,
                        denominator = it.beatType,
                    )
                }.ifEmpty { listOf(TimeSignature.default) }
        val tempos =
            vvProject.song.tempos
                .map { Tempo((it.position * tickRate).roundToLong(), it.bpm.toDouble()) }
                .ifEmpty { listOf(Tempo.default) }
        val transformer = tempos.toTickTimeTransformer()
        val tracks =
            vvProject.song.trackOrder.mapIndexedNotNull { index, key ->
                vvProject.song.tracks[key]?.let { parseTrack(index, it, transformer, tickRate) }
            }
        return Project(
            format = Format.Vvproj,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseTrack(
        index: Int,
        track: VvTrack,
        transformer: TickTimeTransformer,
        tickRate: Double,
    ): Track =
        Track(
            id = index,
            name = track.name.ifEmpty { "Track ${index + 1}" },
            notes =
                track.notes.mapIndexed { noteIndex, note ->
                    Note(
                        id = noteIndex,
                        key = note.noteNumber,
                        lyric = note.lyric.ifEmpty { DEFAULT_LYRIC },
                        tickOn = (note.position * tickRate).roundToLong(),
                        tickOff = ((note.position + note.duration) * tickRate).roundToLong(),
                    )
                },
            pitch = parsePitch(track.pitchEditData, transformer),
        )

    private fun parsePitch(
        pitchEditData: List<Double>,
        transformer: TickTimeTransformer,
    ): Pitch? {
        if (pitchEditData.isEmpty()) return null
        val data = mutableListOf<Pair<Long, Double?>>()
        var secs = 0.0
        var lastWasPitch = false
        for (frequency in pitchEditData) {
            val tick = transformer.secToTick(secs)
            if (frequency == -1.0) {
                if (lastWasPitch) data.add(tick to null)
                lastWasPitch = false
            } else {
                if (!lastWasPitch) data.add(tick to null)
                data.add(tick to frequencyToKey(frequency))
                lastWasPitch = true
            }
            secs += PITCH_SAMPLE_SECS
        }
        if (lastWasPitch) data.add(transformer.secToTick(secs) to null)
        return data.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
    }

    suspend fun generate(project: Project): ExportResult {
        val transformer = project.tempos.toTickTimeTransformer()
        val trackOrder = mutableListOf<String>()
        val tracks = mutableMapOf<String, VvTrack>()
        for (track in project.tracks) {
            val key = generateUUID()
            trackOrder.add(key)
            tracks[key] = generateTrack(track, transformer)
        }
        val song =
            VvSong(
                tpqn = TICKS_IN_BEAT,
                tempos =
                    project.tempos.map {
                        VvTempo(position = it.tickPosition, bpm = it.bpm.roundToInt())
                    },
                timeSignatures =
                    project.timeSignatures.map {
                        VvTimeSignature(
                            measureNumber = it.measurePosition + 1,
                            beats = it.numerator,
                            beatType = it.denominator,
                        )
                    },
                tracks = tracks,
                trackOrder = trackOrder,
            )
        val content = json.encodeToString(VvProject.serializer(), VvProject(song = song))
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Vvproj.getFileName(project.name), listOf())
    }

    private fun generateTrack(
        track: Track,
        transformer: TickTimeTransformer,
    ): VvTrack =
        VvTrack(
            name = track.name,
            notes =
                track.notes.map {
                    VvNote(
                        id = generateUUID(),
                        position = it.tickOn,
                        duration = it.length,
                        noteNumber = it.key,
                        lyric = it.lyric.takeIf { lyric -> lyric.isKana() } ?: DEFAULT_LYRIC,
                    )
                },
            pitchEditData = generatePitch(track, transformer),
        )

    private fun generatePitch(
        track: Track,
        transformer: TickTimeTransformer,
    ): List<Double> {
        val pitch = track.pitch ?: return listOf()
        val absoluteData = pitch.getAbsoluteData(track.notes) ?: return listOf()
        val secsData =
            absoluteData.map { (tick, value) -> transformer.tickToSec(tick) to value }
        val maxSecs = secsData.lastOrNull { it.second != null }?.first ?: return listOf()
        val result = mutableListOf<Double>()
        var index = 0
        var secs = 0.0
        while (secs < maxSecs) {
            while (index + 1 < secsData.size && secsData[index + 1].first <= secs) index++
            val (pointSecs, pointValue) = secsData[index]
            val next = secsData.getOrNull(index + 1)
            val value =
                when {
                    pointValue == null -> null
                    next == null || next.second == null ->
                        pointValue.takeIf { secs == pointSecs }
                    next.first <= pointSecs -> pointValue
                    else -> {
                        val ratio = (secs - pointSecs) / (next.first - pointSecs)
                        pointValue + (next.second!! - pointValue) * ratio
                    }
                }
            result.add(value?.let { keyToFrequency(it) } ?: -1.0)
            secs += PITCH_SAMPLE_SECS
        }
        return result
    }

    private fun frequencyToKey(frequency: Double): Double = A4_KEY + 12 * (ln(frequency / A4_FREQUENCY) / ln(2.0))

    private fun keyToFrequency(key: Double): Double = A4_FREQUENCY * 2.0.pow((key - A4_KEY) / 12)

    private fun String.isKana(): Boolean =
        isNotEmpty() && all { it in '\u3040'..'\u30ff' || it == '\u3000' || it == ' ' }
}
