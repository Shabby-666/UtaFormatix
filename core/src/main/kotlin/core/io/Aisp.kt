package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_LYRIC
import core.model.ExportResult
import core.model.Format
import core.model.ImportParams
import core.model.Note
import core.model.Pitch
import core.model.Project
import core.model.Tempo
import core.model.TimeSignature
import core.model.Track
import core.process.lyrics.chinese.toPinyinSyllables
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToLong

/**
 * AISingers Studio project file (.aisp), ported from LibreSVIP's `aisp` plugin.
 *
 * The file consists of two lines: a JSON object for the head (tempo, meter) and one for the body
 * (tracks).
 */
object Aisp {
    private const val TICK_RATE = 15L
    private const val KEY_OFFSET = 12
    private const val DEFAULT_PIT = "0x500"

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = false
        }

    @Serializable
    private data class AisTempo(
        @SerialName("tempo_float") val tempo: Double? = null,
        @SerialName("start_128") val start128: Long = 0,
        @SerialName("start_bar") val startBar: Int = 0,
        @SerialName("start_beat_in_bar") val startBeatInBar: Int? = null,
    )

    @Serializable
    private data class AisTimeSignature(
        @SerialName("beat_zi") val beatZi: Int = 4,
        @SerialName("beat_mu") val beatMu: Int = 4,
        @SerialName("start_bar") val startBar: Int = 0,
    )

    @Serializable
    private data class AisHead(
        val tempo: List<AisTempo> = listOf(),
        val signature: List<AisTimeSignature> = listOf(),
        val flags: Int = -256,
        val flage: Int = -128,
        val time: Long? = null,
        val bar: Int? = null,
    )

    @Serializable
    private data class AisNote(
        @SerialName("s") val start: Long = 0,
        @SerialName("l") val length: Long = 0,
        @SerialName("m") val midiNo: Int = 60,
        @SerialName("ly") val lyric: String? = null,
        @SerialName("py") val pinyin: String? = null,
        @SerialName("vel") val velocity: Int? = 50,
        @SerialName("tri") val triple: Boolean? = false,
        @SerialName("pit") val pit: JsonElement? = null,
        @SerialName("bc") val bc: Int? = 0,
        @SerialName("bj") val bj: Int? = 0,
        @SerialName("bq") val bq: Int? = 0,
    )

    @Serializable
    private data class AisPattern(
        val uid: Int? = null,
        @SerialName("s") val start: Long = 0,
        @SerialName("l") val length: Long? = null,
        @SerialName("n") val notes: List<AisNote> = listOf(),
    )

    @Serializable
    private data class AisTrack(
        @SerialName("i") val index: Int? = null,
        @SerialName("s") val solo: Boolean? = false,
        @SerialName("m") val mute: Boolean? = false,
        @SerialName("v") val volume: Double? = 0.0,
        @SerialName("n") val name: String? = null,
        @SerialName("t") val trackType: Int = 0,
        @SerialName("sn") val singerNameCn: String? = null,
        @SerialName("se") val singerNameEn: String? = "",
        @SerialName("sh") val singerHeadPath: String? = "",
        @SerialName("im") val items: List<AisPattern> = listOf(),
    )

    @Serializable
    private data class AisBody(
        val tracks: List<AisTrack> = listOf(),
    )

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val content = file.readText()
        val (headText, bodyText) =
            content.split("\n", limit = 2).takeIf { it.size == 2 }
                ?: throw IllegalFileException.IllegalAispFile()
        val head =
            runCatching { json.decodeFromString(AisHead.serializer(), headText.trim()) }
                .getOrElse { throw IllegalFileException.IllegalAispFile() }
        val body =
            runCatching { json.decodeFromString(AisBody.serializer(), bodyText.trim()) }
                .getOrElse { throw IllegalFileException.IllegalAispFile() }
        val timeSignatures =
            head.signature
                .map { TimeSignature(it.startBar, it.beatZi, it.beatMu) }
                .ifEmpty { listOf(TimeSignature.default) }
        val tempos =
            head.tempo
                .mapNotNull { tempo -> tempo.tempo?.let { Tempo(tempo.start128 * TICK_RATE, it) } }
                .ifEmpty { listOf(Tempo.default) }
        val tracks =
            body.tracks.mapIndexedNotNull { index, track ->
                if (track.trackType != 0) return@mapIndexedNotNull null
                parseTrack(index, track)
            }
        return Project(
            format = Format.Aisp,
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
        track: AisTrack,
    ): Track {
        val notes = mutableListOf<Note>()
        val pitchData = mutableListOf<Pair<Long, Double?>>()
        for (item in track.items) {
            val tickPrefix = item.start * TICK_RATE
            for (aisNote in item.notes) {
                val tickOn = aisNote.start * TICK_RATE + tickPrefix
                val tickOff = tickOn + aisNote.length * TICK_RATE
                val key = aisNote.midiNo + KEY_OFFSET
                notes.add(
                    Note(
                        id = notes.size,
                        key = key,
                        lyric = aisNote.lyric ?: DEFAULT_LYRIC,
                        tickOn = tickOn,
                        tickOff = tickOff,
                    ),
                )
                val pit = aisNote.pit?.let { parsePit(it) }.orEmpty()
                if (pit.isNotEmpty()) {
                    val tickStep = (tickOff - tickOn).toDouble() / pit.size
                    pitchData.add(tickOn to null)
                    pit.forEachIndexed { pitIndex, value ->
                        pitchData.add((tickOn + tickStep * pitIndex).roundToLong() to (key + value / 10))
                    }
                    pitchData.add(tickOff to null)
                }
            }
        }
        return Track(
            id = index,
            name = track.name ?: "Track ${index + 1}",
            notes = notes,
            pitch = pitchData.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) },
        )
    }

    private fun parsePit(pit: JsonElement): List<Double> {
        val values = mutableListOf<Double>()
        val elements =
            when (pit) {
                is JsonArray -> pit.toList()
                else -> listOf(pit)
            }
        for (element in elements) {
            val text = (element as? JsonPrimitive)?.content ?: continue
            val parts = text.split("x", limit = 2)
            val number = parts[0].toDoubleOrNull() ?: continue
            val repeat = parts.getOrNull(1)?.toIntOrNull() ?: 1
            repeat(repeat.coerceAtLeast(1)) { values.add(number) }
        }
        return values
    }

    suspend fun generate(project: Project): ExportResult {
        val head =
            AisHead(
                tempo =
                    project.tempos.map {
                        AisTempo(tempo = it.bpm, start128 = it.tickPosition / TICK_RATE, startBar = 0)
                    },
                signature =
                    project.timeSignatures.map {
                        AisTimeSignature(it.numerator, it.denominator, it.measurePosition)
                    },
                time =
                    project.tracks
                        .maxOfOrNull { track ->
                            track.notes.maxOfOrNull { it.tickOff } ?: 0
                        }?.div(TICK_RATE),
                bar = 100,
            )
        val body =
            AisBody(
                tracks =
                    project.tracks.mapIndexed { index, track ->
                        AisTrack(
                            index = index,
                            name = track.name,
                            items =
                                listOf(
                                    AisPattern(
                                        uid = index,
                                        start = 0,
                                        length = (track.notes.maxOfOrNull { it.tickOff } ?: 0) / TICK_RATE,
                                        notes =
                                            track.notes.map {
                                                AisNote(
                                                    start = it.tickOn / TICK_RATE,
                                                    length = it.length / TICK_RATE,
                                                    midiNo = it.key - KEY_OFFSET,
                                                    lyric = it.lyric,
                                                    pinyin = it.phoneme ?: it.lyric.toPinyinSyllables(),
                                                    pit = JsonPrimitive(DEFAULT_PIT),
                                                )
                                            },
                                    ),
                                ),
                        )
                    },
            )
        val content =
            json.encodeToString(AisHead.serializer(), head) + "\n" +
                json.encodeToString(AisBody.serializer(), body)
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Aisp.getFileName(project.name), listOf())
    }
}
