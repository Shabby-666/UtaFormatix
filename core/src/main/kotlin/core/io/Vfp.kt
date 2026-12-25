package core.io

import core.exception.IllegalFileException
import core.external.JsZip
import core.external.JsZipOption
import core.model.DEFAULT_BPM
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
import core.process.resetTimeAxis
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import core.util.runCatchingCancellable
import kotlinx.coroutines.await
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.w3c.files.Blob
import org.w3c.files.File
import kotlin.math.ceil
import kotlin.math.roundToLong

/**
 * VOX Factory project file (.vfp), ported from LibreSVIP's `vfp` plugin.
 */
object Vfp {
    private const val PROJECT_ENTRY_NAME = "project.json"
    private const val CLIP_LENGTH_QUARTERS = 32
    private const val DEFAULT_LOOP_LENGTH_QUARTERS = 16
    private const val DEFAULT_SYLLABLE = "la"
    private const val F0_SECS_STEP = 1024.0 / 44100.0

    private val json =
        Json {
            ignoreUnknownKeys = true
            encodeDefaults = true
            explicitNulls = false
        }

    @Serializable
    private data class VoxVibratoParam(
        val start: Double = 0.0,
        val phase: Double = 0.0,
        val frequency: Double = 5.0,
        val amplitude: Double = 0.0,
        @SerialName("fadeIn") val fadeIn: Double = 0.2,
        @SerialName("fadeOut") val fadeOut: Double = 0.2,
    )

    @Serializable
    private data class VoxGrowlParam(
        val start: Double = 0.0,
        val duration: Double = 0.0,
    )

    @Serializable
    private data class VoxCorrectionParam(
        val modulation: Double = 1.0,
        val center: Double = 0.0,
    )

    @Serializable
    private data class VoxPitchPoint(
        val quarter: Double = 0.0,
        val pitch: Double = 0.0,
        val connected: Boolean = true,
    )

    @Serializable
    private data class VoxNote(
        val time: Double = 0.0,
        val midi: Int = 60,
        val name: String = "",
        val syllable: String = "",
        val ticks: Double = 0.0,
        @SerialName("durationTicks") val durationTicks: Double = 0.0,
        val duration: Double = 0.25,
        val velocity: Int = 1,
        @SerialName("noteType") val noteType: String? = null,
        @SerialName("vibratoDepth") val vibratoDepth: Double? = null,
        @SerialName("preBend") val preBend: Double? = null,
        @SerialName("postBend") val postBend: Double? = null,
        @SerialName("harmonicRatio") val harmonicRatio: Double? = null,
        @SerialName("pitchBends") val pitchBends: List<Double> = listOf(),
        @SerialName("vibratoParam") val vibratoParam: VoxVibratoParam = VoxVibratoParam(),
        @SerialName("growlParam") val growlParam: VoxGrowlParam = VoxGrowlParam(),
        @SerialName("correctionParam") val correctionParam: VoxCorrectionParam = VoxCorrectionParam(),
    )

    @Serializable
    private data class VoxMetadata(
        val style: String = "Normal.A",
        val accent: String = "en-us",
        val transpose: Int = 0,
        @SerialName("harmonicRatio") val harmonicRatio: Double = 1.0,
        @SerialName("pitchDetection") val pitchDetection: String? = "Accurate",
        val instrument: String? = null,
    )

    @Serializable
    private data class VoxAudioViewProperty(
        val view: String = "waveform",
        val colormap: String = "Heated Metal",
        val window: String = "Hann",
        @SerialName("windowSize") val windowSize: Int = 1024,
        @SerialName("hopSize") val hopSize: Int = 256,
        @SerialName("fMin") val fMin: Double = 27.5,
        @SerialName("fMax") val fMax: Double? = null,
        @SerialName("levelMin") val levelMin: Double? = null,
        @SerialName("levelMax") val levelMax: Double? = null,
        @SerialName("levelScale") val levelScale: String = "dB",
        @SerialName("numBins") val numBins: Int = 230,
        @SerialName("binsPerOctave") val binsPerOctave: Int = 24,
    )

    @Serializable
    private data class VoxClip(
        val name: String = "",
        @SerialName("startQuarter") val startQuarter: Double = 0.0,
        @SerialName("offsetQuarter") val offsetQuarter: Double = 0.0,
        val length: Double = CLIP_LENGTH_QUARTERS.toDouble(),
        @SerialName("useSource") val useSource: Boolean = false,
        @SerialName("audioDataKey") val audioDataKey: String? = null,
        @SerialName("audioDataOrder") val audioDataOrder: List<String> = listOf(),
        @SerialName("audioDataQuarter") val audioDataQuarter: Double = 0.0,
        @SerialName("noteBank") val noteBank: Map<String, VoxNote> = mapOf(),
        @SerialName("noteOrder") val noteOrder: List<String> = listOf(),
        @SerialName("pitchPointBank") val pitchPointBank: Map<String, VoxPitchPoint> = mapOf(),
        @SerialName("pitchPointOrder") val pitchPointOrder: List<String> = listOf(),
        @SerialName("nextNoteIndex") val nextNoteIndex: Int = 0,
        @SerialName("endOfTrackTicks") val endOfTrackTicks: Double? = null,
        @SerialName("thumbnailDataKey") val thumbnailDataKey: String? = null,
        @SerialName("pinnedAudioDataOrder") val pinnedAudioDataOrder: List<String> = listOf(),
        val metadata: VoxMetadata = VoxMetadata(),
        @SerialName("sourceAudioDataKey") val sourceAudioDataKey: String? = null,
        @SerialName("processKey") val processKey: String? = null,
        val type: String = "vocal",
        @SerialName("lengthType") val lengthType: String = "quarter",
    )

    @Serializable
    private data class VoxVocalTrack(
        val name: String = "",
        val instrument: String? = null,
        val h: Int = 3,
        val color: String = "#7878f1",
        val volume: Double = 1.0,
        val pan: Double = 0.0,
        val solo: Boolean = false,
        val mute: Boolean = false,
        val arm: Boolean = false,
        @SerialName("clipOrder") val clipOrder: List<String> = listOf(),
        @SerialName("deviceBank") val deviceBank: Map<String, JsonElement> = mapOf(),
        @SerialName("deviceOrder") val deviceOrder: List<String> = listOf(),
        @SerialName("devicePreset") val devicePreset: String? = "leadVocal",
        @SerialName("audioViewProperty")
        val audioViewProperty: VoxAudioViewProperty = VoxAudioViewProperty(),
        val type: String = "vocal",
        @SerialName("clipBank") val clipBank: Map<String, VoxClip> = mapOf(),
    )

    @Serializable
    private data class VoxMaster(
        val volume: Double = 1.0,
        val pan: Double = 0.0,
    )

    @Serializable
    private data class VoxProject(
        val version: String = "0.17.0",
        val tempo: Double = DEFAULT_BPM,
        @SerialName("timeSignature") val timeSignature: List<Int> = listOf(4, 4),
        val loop: List<Double>? = listOf(0.0, DEFAULT_LOOP_LENGTH_QUARTERS.toDouble()),
        @SerialName("projectType") val projectType: String = "daw",
        @SerialName("projectName") val projectName: String = "Untitled Project",
        @SerialName("trackBank") val trackBank: Map<String, JsonElement> = mapOf(),
        @SerialName("trackOrder") val trackOrder: List<String> = listOf(),
        @SerialName("selectedTrackBank") val selectedTrackBank: List<String> = listOf(),
        @SerialName("selectedClipBank") val selectedClipBank: List<JsonElement> = listOf(),
        @SerialName("selectedNoteBank") val selectedNoteBank: List<JsonElement> = listOf(),
        @SerialName("selectedPitchPointBank")
        val selectedPitchPointBank: List<JsonElement> = listOf(),
        val master: VoxMaster = VoxMaster(),
        @SerialName("soloEnabled") val soloEnabled: Boolean = false,
        @SerialName("muteEnabled") val muteEnabled: Boolean = false,
        @SerialName("workingSoloTracks") val workingSoloTracks: List<String> = listOf(),
        @SerialName("workingMuteTracks") val workingMuteTracks: List<String> = listOf(),
        @SerialName("forceMonophonic") val forceMonophonic: Boolean = false,
        @SerialName("refreshExpressions") val refreshExpressions: Boolean = true,
        @SerialName("saveAllAudioDataBank") val saveAllAudioDataBank: Boolean = false,
        @SerialName("isRomaji") val isRomaji: Boolean = false,
        @SerialName("audioDataBank") val audioDataBank: Map<String, JsonElement> = mapOf(),
    )

    private val elementJson = Json { ignoreUnknownKeys = true }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val zip =
            runCatchingCancellable { JsZip().loadAsync(file.readAsArrayBuffer()).await() }
                .getOrElse { throw IllegalFileException.IllegalVfpFile() }
        val entry = zip.file(PROJECT_ENTRY_NAME) ?: throw IllegalFileException.IllegalVfpFile()
        val text =
            runCatchingCancellable { entry.async("string").await() as String }
                .getOrElse { throw IllegalFileException.IllegalVfpFile() }
        val root =
            runCatching { elementJson.parseToJsonElement(text).jsonObject }
                .getOrElse { throw IllegalFileException.IllegalVfpFile() }
        val tempo = root.double("tempo") ?: DEFAULT_BPM
        val timeSignatureValues = root["timeSignature"]?.jsonArray?.mapNotNull { it.jsonPrimitive.intOrNull }
        val numerator = timeSignatureValues?.getOrNull(0) ?: 4
        val denominator = timeSignatureValues?.getOrNull(1) ?: 4
        val timeSignature = TimeSignature(0, numerator, denominator)
        val tempos = listOf(Tempo(0, tempo))
        val transformer = tempos.toTickTimeTransformer()
        val trackBank = root["trackBank"]?.jsonObject ?: JsonObject(mapOf())
        val trackOrder =
            root["trackOrder"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: trackBank.keys.toList()
        val orderedKeys = trackOrder.filter { it in trackBank } + trackBank.keys.filter { it !in trackOrder }
        val tracks =
            orderedKeys.mapNotNull { key ->
                val track = trackBank[key]?.jsonObject ?: return@mapNotNull null
                if (track.string("type") == "audio") return@mapNotNull null
                parseTrack(track, transformer, params)
            }
        return Project(
            format = Format.Vfp,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks.mapIndexed { index, track -> track.copy(id = index) },
            timeSignatures = listOf(timeSignature),
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseTrack(
        track: JsonObject,
        transformer: TickTimeTransformer,
        params: ImportParams,
    ): Track {
        val name = track.string("name").orEmpty()
        val clipBank = track["clipBank"]?.jsonObject ?: JsonObject(mapOf())
        val clipOrder =
            track["clipOrder"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                ?: clipBank.keys.toList()
        val orderedClips = clipOrder.filter { it in clipBank } + clipBank.keys.filter { it !in clipOrder }
        val notes = mutableListOf<Note>()
        val pitchData = mutableListOf<Pair<Long, Double?>>()
        for (clipKey in orderedClips) {
            val clip = clipBank[clipKey]?.jsonObject ?: continue
            if (clip.string("type") == "audio") continue
            val startQuarter = clip.double("startQuarter") ?: 0.0
            val offsetQuarter = clip.double("offsetQuarter") ?: 0.0
            val clipOffset = (TICKS_IN_BEAT * (startQuarter - offsetQuarter)).roundToLong()
            val noteBank = clip["noteBank"]?.jsonObject ?: JsonObject(mapOf())
            val noteOrder =
                clip["noteOrder"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                    ?: noteBank.keys.toList()
            val orderedNotes = noteOrder.filter { it in noteBank } + noteBank.keys.filter { it !in noteOrder }
            for (noteKey in orderedNotes) {
                val note = noteBank[noteKey]?.jsonObject ?: continue
                val ticks = note.double("ticks") ?: 0.0
                val durationTicks = note.double("durationTicks") ?: 0.0
                val startPos = ticks.roundToLong() + clipOffset
                val endPos = startPos + durationTicks.roundToLong()
                if (notes.isNotEmpty() && startPos < notes.last().tickOff) {
                    val last = notes.last()
                    notes[notes.lastIndex] = last.copy(tickOff = maxOf(last.tickOn, startPos))
                }
                notes.add(
                    Note(
                        id = notes.size,
                        key = note.int("midi") ?: 60,
                        lyric = note.string("name").orEmpty().ifEmpty { DEFAULT_LYRIC },
                        tickOn = startPos,
                        tickOff = endPos,
                        phoneme = note.string("syllable"),
                    ),
                )
                if (!params.simpleImport) {
                    val pitchBends =
                        note["pitchBends"]
                            ?.jsonArray
                            ?.mapNotNull { it.jsonPrimitive.doubleOrNull }
                            .orEmpty()
                    if (pitchBends.isNotEmpty()) {
                        val midi = note.int("midi") ?: 60
                        val preBend = note.double("preBend") ?: 0.0
                        val pitchStart = (ticks + clipOffset + preBend).roundToLong()
                        val pitchStartSecs = transformer.tickToSec(pitchStart)
                        val pitchEndSecs = pitchStartSecs + F0_SECS_STEP * pitchBends.size
                        val pitchEnd = transformer.secToTick(pitchEndSecs)
                        val pitchStep = (pitchEnd - pitchStart).toDouble() / pitchBends.size
                        pitchData.add(pitchStart to null)
                        pitchBends.forEachIndexed { index, bend ->
                            pitchData.add((pitchStart + (index * pitchStep).toLong()) to (midi + bend))
                        }
                        pitchData.add(pitchEnd to null)
                    }
                }
            }
            if (!params.simpleImport) {
                val pitchBank = clip["pitchPointBank"]?.jsonObject ?: JsonObject(mapOf())
                val pitchOrder =
                    clip["pitchPointOrder"]?.jsonArray?.mapNotNull { it.jsonPrimitive.contentOrNull }
                        ?: pitchBank.keys.toList()
                val pitchPoints =
                    pitchOrder.mapNotNull { pitchBank[it]?.jsonObject }.sortedBy { it.double("quarter") ?: 0.0 }
                if (pitchPoints.isNotEmpty()) {
                    var runStartIndex = 0
                    val runs = mutableListOf<List<JsonObject>>()
                    var current = mutableListOf<JsonObject>()
                    for (index in pitchPoints.indices) {
                        if (current.isNotEmpty() && !(pitchPoints[index - 1].boolean("connected") ?: true)) {
                            runs.add(current)
                            current = mutableListOf()
                        }
                        current.add(pitchPoints[index])
                    }
                    if (current.isNotEmpty()) runs.add(current)
                    for (run in runs) {
                        val firstTick =
                            ((run.first().double("quarter") ?: 0.0) * TICKS_IN_BEAT).roundToLong() + clipOffset
                        val lastTick =
                            ((run.last().double("quarter") ?: 0.0) * TICKS_IN_BEAT).roundToLong() + clipOffset
                        pitchData.add(firstTick to null)
                        for (point in run) {
                            val tick = ((point.double("quarter") ?: 0.0) * TICKS_IN_BEAT).roundToLong() + clipOffset
                            pitchData.add(tick to (point.double("pitch") ?: 0.0))
                        }
                        pitchData.add(lastTick to null)
                    }
                }
            }
        }
        val pitch =
            pitchData.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
        return Track(
            id = 0,
            name = name.ifEmpty { "Track 1" },
            notes = notes,
            pitch = pitch,
        )
    }

    suspend fun generate(project: Project): ExportResult {
        val source =
            if (project.tempos.size != 1) {
                project.resetTimeAxis()
            } else {
                project
            }
        val transformer = source.tempos.toTickTimeTransformer()
        val prefix = generateRandomPrefix()
        val trackBank = mutableMapOf<String, JsonElement>()
        val trackOrder = mutableListOf<String>()
        source.tracks.forEachIndexed { index, track ->
            val clipBank = generateClips(track, transformer, prefix)
            val trackKey = "$prefix-tr$index"
            val voxTrack =
                VoxVocalTrack(
                    name = track.name,
                    clipOrder = clipBank.keys.sorted(),
                    clipBank = clipBank,
                )
            trackBank[trackKey] = elementJson.encodeToJsonElement(VoxVocalTrack.serializer(), voxTrack)
            trackOrder.add(trackKey)
        }
        val timeSignature = source.timeSignatures.firstOrNull() ?: TimeSignature.default
        val voxProject =
            VoxProject(
                tempo = source.tempos.firstOrNull()?.bpm ?: DEFAULT_BPM,
                timeSignature = listOf(timeSignature.numerator, timeSignature.denominator),
                projectName = source.name,
                trackBank = trackBank,
                trackOrder = trackOrder.sorted(),
            )
        val text = json.encodeToString(VoxProject.serializer(), voxProject)
        val zip = JsZip()
        zip.file(PROJECT_ENTRY_NAME, text)
        zip.file("resources/", "")
        val option =
            JsZipOption().also {
                it.type = "blob"
                it.mimeType = "application/octet-stream"
            }
        val blob = zip.generateAsync(option).await() as Blob
        return ExportResult(blob, Format.Vfp.getFileName(project.name), listOf())
    }

    private fun generateClips(
        track: Track,
        transformer: TickTimeTransformer,
        prefix: String,
    ): Map<String, VoxClip> {
        val noteBank = mutableMapOf<String, VoxNote>()
        val noteKeys = mutableListOf<String>()
        track.notes.forEachIndexed { index, note ->
            val startSecs = transformer.tickToSec(note.tickOn)
            val durationSecs = transformer.tickDistanceToSec(note.tickOn, note.tickOff)
            val key = "$prefix-no$index"
            noteBank[key] =
                VoxNote(
                    time = startSecs,
                    duration = durationSecs,
                    ticks = note.tickOn.toDouble(),
                    durationTicks = note.length.toDouble(),
                    midi = note.key,
                    name = note.lyric,
                    syllable = note.phoneme?.ifEmpty { null } ?: DEFAULT_SYLLABLE,
                )
            noteKeys.add(key)
        }
        val pitchSamples = generatePitchSamples(track)
        val clipSpan = CLIP_LENGTH_QUARTERS * TICKS_IN_BEAT
        val maxTicks = track.notes.maxOfOrNull { it.tickOff } ?: 0L
        val clipCount = ceil(maxTicks.toDouble() / clipSpan).toInt()
        val clipBank = mutableMapOf<String, VoxClip>()
        for (clipIndex in 0 until clipCount) {
            val startTicks = clipIndex.toLong() * clipSpan
            val endTicks = startTicks + clipSpan
            val keys =
                track.notes
                    .withIndex()
                    .filter { (_, note) -> note.tickOn in startTicks until endTicks }
                    .map { noteKeys[it.index] }
            val pitchBank = mutableMapOf<String, VoxPitchPoint>()
            val pitchOrder = mutableListOf<String>()
            for ((tick, value, connected) in pitchSamples) {
                if (tick < startTicks || tick >= endTicks) continue
                val key = "$prefix-pp$clipIndex-${pitchOrder.size}"
                pitchBank[key] =
                    VoxPitchPoint(
                        quarter = tick.toDouble() / TICKS_IN_BEAT,
                        pitch = value,
                        connected = connected,
                    )
                pitchOrder.add(key)
            }
            clipBank["$prefix-cl$clipIndex"] =
                VoxClip(
                    startQuarter = (CLIP_LENGTH_QUARTERS * clipIndex).toDouble(),
                    offsetQuarter = (CLIP_LENGTH_QUARTERS * clipIndex).toDouble(),
                    length = CLIP_LENGTH_QUARTERS.toDouble(),
                    noteBank = keys.associateWith { noteBank.getValue(it) },
                    noteOrder = keys,
                    pitchPointBank = pitchBank,
                    pitchPointOrder = pitchOrder,
                    nextNoteIndex = track.notes.size,
                )
        }
        return clipBank
    }

    private data class PitchSample(
        val tick: Long,
        val value: Double,
        val connected: Boolean,
    )

    private fun generatePitchSamples(track: Track): List<PitchSample> {
        val pitch = track.pitch ?: return listOf()
        val data = pitch.getAbsoluteData(track.notes) ?: return listOf()
        val result = mutableListOf<PitchSample>()
        val run = mutableListOf<Pair<Long, Double>>()

        fun flush() {
            if (run.isEmpty()) return
            run.forEachIndexed { index, (tick, value) ->
                result.add(PitchSample(tick, value, index < run.lastIndex))
            }
            run.clear()
        }
        for ((tick, value) in data) {
            if (value == null || tick < 0) {
                flush()
            } else {
                run.add(tick to value)
            }
        }
        flush()
        return result
    }

    private fun generateRandomPrefix(): String {
        val chars = "0123456789abcdef"
        return buildString {
            repeat(10) { append(chars.random()) }
        }
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content

    private fun JsonObject.double(key: String): Double? = (this[key] as? JsonPrimitive)?.doubleOrNull

    private fun JsonObject.int(key: String): Int? = (this[key] as? JsonPrimitive)?.intOrNull

    private fun JsonObject.boolean(key: String): Boolean? = (this[key] as? JsonPrimitive)?.booleanOrNull

    private fun JsonObject.rawString(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
