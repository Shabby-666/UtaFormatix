package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
import core.model.ExportResult
import core.model.Feature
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
import core.process.lyrics.chinese.toPinyinSyllables
import core.process.pitch.TickTimeTransformer
import core.process.pitch.getAbsoluteData
import core.process.pitch.toTickTimeTransformer
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File

/**
 * ACE Studio mobile raw project file (.ace), ported from LibreSVIP's `ace` plugin.
 */
object Ace {
    private const val PITCH_OFFSET = 12
    private val DEFAULT_SCALE = listOf(84, 83, 81, 79, 77, 76, 74, 72, 71, 69, 67, 65, 64, 62, 60)

    private val json =
        Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            encodeDefaults = false
        }

    @Serializable
    private data class AceEnvelopePoint(
        val time: Double = 0.0,
        val envolope: Double = 0.0,
    )

    @Serializable
    private data class AcePitchBend(
        val time: Double = 0.0,
        val pitch: Double = 0.0,
    )

    @Serializable
    private data class AceBreathNote(
        @SerialName("start_time") val startTime: Double = 0.0,
        @SerialName("end_time") val endTime: Double = 0.0,
        val pinyin: String = "br",
    )

    @Serializable
    private data class AceNote(
        @SerialName("start_time") val startTime: Double = 0.0,
        @SerialName("end_time") val endTime: Double = 0.0,
        val pitch: Int = 60,
        val word: String = "",
        val pinyin: String = "",
        @SerialName("pitchBends") val pitchBends: List<AcePitchBend> = listOf(),
        @SerialName("user_pitch") val userPitch: List<AcePitchBend>? = null,
        val br: Boolean = false,
        @SerialName("config") val config: String? = null,
        @SerialName("consonant_time_abs") val consonantTimeAbs: Double? = null,
        @SerialName("key") val key: String? = null,
        @SerialName("scale") val scale: List<Int>? = null,
        @SerialName("energy_envolope") val energyEnvelope: List<AceEnvelopePoint>? = null,
    )

    @Serializable
    private data class AceRoleInfo(
        val name: String = "",
        @SerialName("role_id") val roleId: Int = 0,
    )

    @Serializable
    private data class AceTrack(
        @SerialName("AI_SVS_mode") val aiSvsMode: Boolean = true,
        @SerialName("br_notes") val brNotes: List<AceBreathNote> = listOf(),
        val front: Boolean = false,
        val lyric: String = "",
        @SerialName("unReadLyric") val unreadLyric: String = "",
        @SerialName("mix_info") val mixInfo: String? = null,
        val mute: Boolean = false,
        val notes: List<AceNote> = listOf(),
        val pan: Double = 0.0,
        @SerialName("role_info") val roleInfo: AceRoleInfo = AceRoleInfo(),
        @SerialName("singer_volume") val singerVolume: Double = 1.0,
        val solo: Boolean = false,
        @SerialName("sound_effect") val soundEffect: Int = 0,
    )

    @Serializable
    private data class AceBgmTrack(
        val bpm: Double? = null,
        @SerialName("end_time") val endTime: Double = 0.0,
        @SerialName("file_md5") val fileMd5: String = "",
        @SerialName("file_name") val fileName: String = "",
        @SerialName("file_type") val fileType: String = "",
        val position: Double = 0.0,
        @SerialName("start_time") val startTime: Double = 0.0,
    )

    @Serializable
    private data class AceBgmInfo(
        val tracks: List<AceBgmTrack> = listOf(),
        @SerialName("bgm_volume") val bgmVolume: Double = 1.0,
        val mute: Boolean = false,
        val solo: Boolean = false,
    )

    @Serializable
    private data class AceSetting(
        @SerialName("bgm_volume") val bgmVolume: Double = 1.0,
        @SerialName("sampler_loop") val samplerLoop: Boolean = false,
        @SerialName("singer_volume") val singerVolume: Double = 1.0,
    )

    @Serializable
    private data class AceSongInfo(
        val author: String = "",
        @SerialName("beat_of_bar") val beatOfBar: Int = 4,
        val bpm: Double = 120.0,
        @SerialName("cover_file") val coverFile: String? = null,
        val duration: Double = 0.0,
        @SerialName("first_beat_offset") val firstBeatOffset: Double = 0.0,
        val key: String = "C",
        val lyric: String = "",
        val name: String = "New Project",
        @SerialName("operateScale") val operateScale: List<Int>? = null,
        @SerialName("pinyinLyric") val pinyinLyric: String? = null,
        @SerialName("readLyric") val readLyric: String? = null,
        @SerialName("readPinyinLyric") val readPinyinLyric: String? = null,
        val scale: List<Int> = listOf(),
        @SerialName("segment_of_beat") val segmentOfBeat: Int = 4,
        @SerialName("song_id") val songId: Long = 0,
        val start: Double = 0.0,
        @SerialName("unReadLyric") val unreadLyric: String = "",
        @SerialName("unReadPinyinLyric") val unreadPinyinLyric: String? = null,
        @SerialName("user_id") val userId: Int = 0,
    )

    @Serializable
    private data class AceDebugInfo(
        val device: String = "",
        val os: String = "",
        val platform: String = "android",
        @SerialName("recordType") val recordType: String = "create",
        val version: String = "3.2.5",
    )

    @Serializable
    private data class AceProject(
        @SerialName("bgm_info") val bgmInfo: AceBgmInfo = AceBgmInfo(),
        @SerialName("br_notes") val brNotes: List<AceBreathNote> = listOf(),
        @SerialName("debug_info") val debugInfo: AceDebugInfo? = null,
        val notes: List<AceNote> = listOf(),
        @SerialName("role_info") val roleInfo: AceRoleInfo = AceRoleInfo(),
        val setting: AceSetting = AceSetting(),
        @SerialName("song_info") val songInfo: AceSongInfo = AceSongInfo(),
        val tracks: List<AceTrack> = listOf(),
        val version: Int = 2,
    )

    private fun AceProject.singingTracks(): List<AceTrack> =
        when {
            tracks.isNotEmpty() -> tracks
            notes.isNotEmpty() ->
                listOf(
                    AceTrack(
                        brNotes = brNotes,
                        notes = notes,
                        roleInfo = roleInfo,
                        singerVolume = setting.singerVolume,
                    ),
                )
            else -> listOf()
        }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val text = file.readText()
        val trimmed =
            text.take(text.lastIndexOf('}').takeIf { it >= 0 }?.plus(1) ?: text.length)
        val aceProject =
            runCatching { json.decodeFromString(AceProject.serializer(), trimmed) }
                .getOrElse { throw IllegalFileException.IllegalAceFile() }
        val projectVersion = if (aceProject.notes.isNotEmpty()) 1 else aceProject.version
        val bpm =
            aceProject.bgmInfo.tracks.firstNotNullOfOrNull { it.bpm?.takeIf { bpm -> bpm > 0 } }
                ?: aceProject.songInfo.bpm.takeIf { it > 0 }
                ?: DEFAULT_BPM
        val tempos = listOf(Tempo(0, bpm))
        val transformer = tempos.toTickTimeTransformer()
        val timeSignatures =
            listOf(TimeSignature(0, aceProject.songInfo.beatOfBar.coerceAtLeast(1), 4))
        val tracks =
            aceProject.singingTracks().mapIndexed { index, aceTrack ->
                val (notes, pitch) = parseNotes(aceTrack, projectVersion, transformer)
                Track(
                    id = index,
                    name = aceTrack.roleInfo.name.ifEmpty { "Track ${index + 1}" },
                    notes = notes,
                    pitch = pitch,
                )
            }
        return Project(
            format = Format.Ace,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = tracks,
            timeSignatures = timeSignatures,
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseNotes(
        aceTrack: AceTrack,
        projectVersion: Int,
        transformer: TickTimeTransformer,
    ): Pair<List<Note>, Pitch?> {
        val notes = mutableListOf<Note>()
        val pitchData = mutableListOf<Pair<Long, Double?>>()
        aceTrack.notes.sortedBy { it.startTime }.forEach { aceNote ->
            val realPitch = if (projectVersion < 3) aceNote.pitch - PITCH_OFFSET else aceNote.pitch
            val tickOn = transformer.secToTick(aceNote.startTime)
            val tickOff = transformer.secToTick(aceNote.endTime).takeIf { it > tickOn } ?: (tickOn + 1)
            notes.add(
                Note(
                    id = notes.size,
                    key = realPitch,
                    lyric = selectLyric(aceNote),
                    tickOn = tickOn,
                    tickOff = tickOff,
                ),
            )
            val sourcePitch = aceNote.userPitch?.takeIf { it.isNotEmpty() } ?: aceNote.pitchBends
            val points =
                sourcePitch
                    .filter { it.time <= aceNote.endTime }
                    .map {
                        transformer.secToTick(it.time) to (realPitch + it.pitch)
                    }.sortedBy { it.first }
            if (points.isNotEmpty()) {
                val noteEnd = tickOff
                val endValue = points.last().second
                pitchData.add(points.first().first to null)
                pitchData.addAll(points)
                if (points.last().first < noteEnd) pitchData.add(noteEnd to endValue)
                pitchData.add(noteEnd to null)
            }
        }
        val pitch =
            pitchData.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
        return notes to pitch
    }

    private fun selectLyric(note: AceNote): String {
        val word = note.word.trim()
        val pinyin = note.pinyin.trim()
        if (word.isNotEmpty() && word.any { it in '\u3400'..'\u9fff' } && pinyin.isNotEmpty()) {
            val defaultPinyin = word.toPinyinSyllables().replace(" ", "")
            if (!pinyin.equals(defaultPinyin, ignoreCase = true)) {
                return pinyin
            }
        }
        if (word.isNotEmpty() && (word.all { it.code < 128 } || word.any { it.isCjkOrKanaOrHangul() })) {
            return word
        }
        return pinyin.ifEmpty { word.ifEmpty { "la" } }
    }

    private fun Char.isCjkOrKanaOrHangul(): Boolean =
        this in '\u3400'..'\u9fff' || this in '\u3040'..'\u30ff' || this in '\uac00'..'\ud7af'

    suspend fun generate(
        project: Project,
        features: List<FeatureConfig>,
    ): ExportResult {
        val transformer = project.tempos.toTickTimeTransformer()
        val exportPitch = features.contains(Feature.ConvertPitch)
        val timeSignature = project.timeSignatures.firstOrNull() ?: TimeSignature.default
        val tracks =
            project.tracks.map { track ->
                val notes = track.notes.filter { it.length > 0 }
                AceTrack(
                    front = true,
                    lyric = notes.joinToString("") { it.lyric },
                    notes = notes.map { generateNote(it, track, transformer, exportPitch) },
                    roleInfo = AceRoleInfo(name = track.name),
                )
            }
        val duration =
            project.tracks
                .flatMap { it.notes }
                .maxOfOrNull { transformer.tickToSec(it.tickOff) } ?: 0.0
        val firstNoteTime =
            project.tracks
                .flatMap { it.notes }
                .minOfOrNull { transformer.tickToSec(it.tickOn) } ?: 0.0
        val aceProject =
            AceProject(
                debugInfo = AceDebugInfo(),
                songInfo =
                    AceSongInfo(
                        beatOfBar = timeSignature.numerator,
                        bpm = project.tempos.firstOrNull()?.bpm ?: DEFAULT_BPM,
                        duration = duration,
                        firstBeatOffset = firstNoteTime,
                        operateScale = DEFAULT_SCALE,
                        scale = DEFAULT_SCALE,
                        name = project.name,
                    ),
                tracks = tracks,
            )
        val content = json.encodeToString(AceProject.serializer(), aceProject)
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Ace.getFileName(project.name), listOf())
    }

    private fun generateNote(
        note: Note,
        track: Track,
        transformer: TickTimeTransformer,
        exportPitch: Boolean,
    ): AceNote {
        val pitchBends =
            if (exportPitch) {
                track.pitch
                    ?.getAbsoluteData(track.notes)
                    .orEmpty()
                    .filter { (tick, value) -> value != null && tick in note.tickOn..note.tickOff }
                    .map {
                        AcePitchBend(
                            time = transformer.tickToSec(it.first),
                            pitch = (it.second ?: 0.0) - note.key,
                        )
                    }
            } else {
                listOf()
            }
        return AceNote(
            startTime = transformer.tickToSec(note.tickOn),
            endTime = transformer.tickToSec(note.tickOff),
            pitch = note.key + PITCH_OFFSET,
            word = note.lyric,
            pinyin = note.phoneme ?: note.lyric.toPinyinSyllables(),
            pitchBends = pitchBends,
            config = "",
            key = "C",
            scale = DEFAULT_SCALE,
        )
    }
}
