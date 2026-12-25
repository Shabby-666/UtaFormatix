package core.io

import core.exception.IllegalFileException
import core.model.DEFAULT_BPM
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
import core.process.pitch.TickTimeTransformer
import core.process.pitch.getAbsoluteData
import core.process.pitch.toTickTimeTransformer
import core.process.resetTimeAxis
import core.util.nameWithoutExtension
import core.util.readText
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.ceil
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * DiffSinger project file (.ds), ported from LibreSVIP's `ds` plugin.
 */
object Ds {
    private const val PITCH_STEP_SECONDS = 0.005
    private const val TRAILING_SPACE = 0.5
    private const val MIN_ASPIRATION_LENGTH = 0.1
    private const val MAX_ASPIRATION_LENGTH = 0.4
    private const val KEY_IN_OCTAVE = 12
    private const val A4_KEY = 69.0
    private const val A4_FREQUENCY = 440.0

    private val json = Json { ignoreUnknownKeys = true }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val root =
            runCatching { json.parseToJsonElement(file.readText()) }
                .getOrElse { throw IllegalFileException.IllegalDsFile() }
        val items =
            when (root) {
                is JsonArray -> root
                else -> throw IllegalFileException.IllegalDsFile()
            }
        val tempos = listOf(Tempo(0, DEFAULT_BPM))
        val transformer = tempos.toTickTimeTransformer()
        val notes = mutableListOf<Note>()
        val pitchData = mutableListOf<Pair<Long, Double?>>()
        for (element in items) {
            val item = element as? JsonObject ?: continue
            parseItem(item, transformer, notes)
            if (!params.simpleImport) {
                parsePitch(item, transformer, pitchData)
            }
        }
        val pitch =
            pitchData.takeIf { it.isNotEmpty() }?.let { Pitch(it, isAbsolute = true) }
        val track =
            Track(
                id = 0,
                name = "Track 1",
                notes = notes,
                pitch = pitch,
            )
        return Project(
            format = Format.Ds,
            inputFiles = listOf(file),
            name = file.nameWithoutExtension,
            tracks = if (notes.isEmpty() && pitch == null) listOf() else listOf(track),
            timeSignatures = listOf(TimeSignature.default),
            tempos = tempos,
            measurePrefix = 0,
            importWarnings = listOf(),
        )
    }

    private fun parseItem(
        item: JsonObject,
        transformer: TickTimeTransformer,
        allNotes: MutableList<Note>,
    ) {
        val textList = item.stringList("text")
        val noteSeq = item.stringList("note_seq")
        val noteDur = item.doubleList("note_dur")
        if (noteDur.isEmpty() || noteSeq.isEmpty()) return
        var noteSlur = item.intList("note_slur")
        if (noteSlur.isEmpty()) noteSlur = List(noteSeq.size) { 0 }
        val offset = item.double("offset") ?: 0.0
        var curSecs = offset
        var prevIsBreath = false
        var groupIndex = -1
        for (index in noteSlur.indices) {
            if (index >= noteDur.size || index >= noteSeq.size) break
            if (index == 0 || noteSlur[index] == 0) groupIndex++
            val text = textList.getOrNull(groupIndex) ?: textList.getOrNull(0) ?: ""
            val duration = noteDur[index]
            val curTick = transformer.secToTick(curSecs)
            val nextTick = transformer.secToTick(curSecs + duration)
            val isSlur = noteSlur[index] != 0
            if (text == "SP") {
                // skip rest
            } else if (text == "AP") {
                prevIsBreath = true
            } else {
                val midi = note2Midi(noteSeq[index])
                if (midi != null) {
                    if (!isSlur) {
                        allNotes.add(
                            Note(
                                id = allNotes.size,
                                key = midi,
                                lyric = text.ifEmpty { DEFAULT_LYRIC },
                                tickOn = curTick,
                                tickOff = nextTick,
                                phoneme = if (prevIsBreath) "V" else null,
                            ),
                        )
                        prevIsBreath = false
                    } else {
                        allNotes.add(
                            Note(
                                id = allNotes.size,
                                key = midi,
                                lyric = "-",
                                tickOn = curTick,
                                tickOff = nextTick,
                            ),
                        )
                    }
                }
            }
            curSecs += duration
        }
    }

    private fun parsePitch(
        item: JsonObject,
        transformer: TickTimeTransformer,
        pitchData: MutableList<Pair<Long, Double?>>,
    ) {
        val timestep = item.double("f0_timestep") ?: return
        val f0Seq = item.doubleList("f0_seq")
        if (f0Seq.isEmpty()) return
        val offset = item.double("offset") ?: 0.0
        val startTick = transformer.secToTick(offset)
        pitchData.add(startTick to null)
        var lastTick = startTick
        f0Seq.forEachIndexed { index, f0 ->
            val tick = transformer.secToTick(offset + timestep * index)
            if (f0 > 0) {
                pitchData.add(tick to hzToMidi(f0))
            }
            lastTick = tick
        }
        pitchData.add(lastTick to null)
    }

    suspend fun generate(project: Project): ExportResult {
        val source =
            if (project.tempos.size != 1 || project.tempos.first().bpm != DEFAULT_BPM) {
                project.resetTimeAxis(DEFAULT_BPM)
            } else {
                project
            }
        val transformer = source.tempos.toTickTimeTransformer()
        val track =
            source.tracks.firstOrNull { it.notes.isNotEmpty() }
                ?: throw IllegalFileException.IllegalDsFile()
        val dsNotes = encodeNotes(track.notes, transformer)
        val item = buildItem(dsNotes, track, transformer)
        val content = JsonArray(listOf(item)).toString()
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/json"))
        return ExportResult(blob, Format.Ds.getFileName(project.name), listOf())
    }

    private data class DsPhonemeItem(
        val phoneme: String,
        val duration: Double? = null,
        val noteName: String = "",
    )

    private data class DsNoteData(
        val duration: Double,
        val consonant: DsPhonemeItem? = null,
        val vowel: DsPhonemeItem,
        val lyric: String,
        val noteName: String,
    ) {
        val isSlur get() = "-" in lyric
    }

    private fun encodeNotes(
        notes: List<Note>,
        transformer: TickTimeTransformer,
    ): List<DsNoteData> {
        val result = mutableListOf<DsNoteData>()
        var prevEndInTicks = 0L
        var prevActualEndSecs = 0.0
        var prevPhoneme = DsPhonemeItem("a")
        for (index in notes.indices) {
            val note = notes[index]
            val prevEndSecs = transformer.tickToSec(prevEndInTicks)
            val curStartTicks = note.tickOn
            val curEndTicks = note.tickOff
            val curStartSecs = transformer.tickToSec(curStartTicks)
            val curEndSecs = transformer.tickToSec(curEndTicks)
            val curActualStartSecs = curStartSecs
            val curActualEndSecs = curEndSecs
            val gap = curActualStartSecs - prevActualEndSecs
            if (gap > 0) {
                if (gap < MIN_ASPIRATION_LENGTH) {
                    val duration = round6(curStartSecs - prevEndSecs)
                    val phoneme = DsPhonemeItem("SP", duration, "rest")
                    result.add(DsNoteData(duration, null, phoneme, "SP", "rest"))
                    prevPhoneme = phoneme
                } else if (gap < MAX_ASPIRATION_LENGTH) {
                    val duration = round6(curStartSecs - prevEndSecs)
                    val phoneme = DsPhonemeItem("AP", duration, "rest")
                    result.add(DsNoteData(duration, null, phoneme, "AP", "rest"))
                    prevPhoneme = phoneme
                } else {
                    val restDuration = round6(gap - MAX_ASPIRATION_LENGTH)
                    val restNoteDuration = round6(curStartSecs - prevEndSecs - MAX_ASPIRATION_LENGTH)
                    val restPhoneme = DsPhonemeItem("SP", restDuration, "rest")
                    result.add(DsNoteData(restNoteDuration, null, restPhoneme, "SP", "rest"))
                    val aspDuration = round6(MAX_ASPIRATION_LENGTH)
                    val aspPhoneme = DsPhonemeItem("AP", aspDuration, "rest")
                    result.add(DsNoteData(aspDuration, null, aspPhoneme, "AP", "rest"))
                    prevPhoneme = aspPhoneme
                }
            }
            val noteName = midiToNote(note.key)
            var consonant: DsPhonemeItem? = null
            val vowel: DsPhonemeItem
            if ("-" in note.lyric) {
                vowel =
                    DsPhonemeItem(
                        phoneme = prevPhoneme.phoneme,
                        duration = round6(curActualEndSecs - curActualStartSecs),
                        noteName = noteName,
                    )
            } else {
                val pinyin = note.phoneme?.takeIf { it.isNotBlank() } ?: lyricToPinyin(note.lyric)
                val split = DsPhonemeDict.split(pinyin)
                if (split != null && split.first.isNotEmpty()) {
                    val consonantNoteName =
                        if (prevPhoneme.phoneme == "SP" || prevPhoneme.phoneme == "AP") {
                            noteName
                        } else {
                            prevPhoneme.noteName
                        }
                    consonant =
                        DsPhonemeItem(
                            phoneme = split.first,
                            duration = null,
                            noteName = consonantNoteName,
                        )
                    vowel =
                        DsPhonemeItem(
                            phoneme = split.second,
                            duration = round6(curActualEndSecs - curStartSecs),
                            noteName = noteName,
                        )
                } else {
                    val phone = split?.second?.ifEmpty { null } ?: pinyin.ifEmpty { "a" }
                    vowel =
                        DsPhonemeItem(
                            phoneme = phone,
                            duration = round6(curActualEndSecs - curActualStartSecs),
                            noteName = noteName,
                        )
                }
            }
            result.add(
                DsNoteData(
                    duration = round6(curEndSecs - curStartSecs),
                    consonant = consonant,
                    vowel = vowel,
                    lyric = symbolRemovedLyric(note.lyric),
                    noteName = noteName,
                ),
            )
            prevEndInTicks = curEndTicks
            prevActualEndSecs = curActualEndSecs
            prevPhoneme = DsPhonemeItem(vowel.phoneme, vowel.duration, vowel.noteName)
        }
        val endPhoneme = DsPhonemeItem("SP", TRAILING_SPACE, "rest")
        result.add(DsNoteData(TRAILING_SPACE, null, endPhoneme, "SP", "rest"))
        return result
    }

    private fun buildItem(
        dsNotes: List<DsNoteData>,
        track: Track,
        transformer: TickTimeTransformer,
    ): JsonObject {
        val inputText = StringBuilder()
        val phonemeSeq = StringBuilder()
        val phonemeCounts = mutableListOf<Int>()
        val inputNoteSeq = StringBuilder()
        val inputDuration = StringBuilder()
        val inputSlur = StringBuilder()
        val isSlurSeq = StringBuilder()
        val phonemeDurSeq = StringBuilder()
        var phonemeDurEnabled = true
        for (i in dsNotes.indices) {
            val note = dsNotes[i]
            val consonant = note.consonant
            val vowel = note.vowel
            inputText.append(note.lyric.replace("-", ""))
            if (!note.isSlur) phonemeCounts.add(1)
            if (consonant != null) {
                phonemeSeq.append(consonant.phoneme).append(' ')
                if (consonant.duration != null) {
                    phonemeDurSeq.append(consonant.duration).append(' ')
                } else if (phonemeDurEnabled) {
                    phonemeDurEnabled = false
                }
                isSlurSeq.append("0 ")
                phonemeCounts[phonemeCounts.lastIndex] += 1
            }
            if (!note.isSlur) {
                phonemeSeq.append(vowel.phoneme)
                phonemeDurSeq.append(vowel.duration)
            }
            inputNoteSeq.append(vowel.noteName)
            inputDuration.append(note.duration)
            isSlurSeq.append(if (note.isSlur) "1" else "0")
            inputSlur.append(if (note.isSlur) "1" else "0")
            if (i < dsNotes.lastIndex) {
                if (!note.isSlur) inputText.append(' ')
                inputNoteSeq.append(' ')
                inputDuration.append(' ')
                inputSlur.append(' ')
                isSlurSeq.append(' ')
                phonemeSeq.append(' ')
                phonemeDurSeq.append(' ')
            }
        }
        val rotatedCounts =
            if (phonemeCounts.isNotEmpty()) {
                phonemeCounts.drop(1) + phonemeCounts.first()
            } else {
                phonemeCounts
            }
        val totalDuration = ceil(dsNotes.sumOf { it.duration } * 1000).toInt()
        val f0Sequence = encodePitch(track, transformer, totalDuration)
        val fields = linkedMapOf<String, JsonElement>()
        fields["text"] = JsonPrimitive(inputText.toString())
        fields["ph_seq"] = JsonPrimitive(phonemeSeq.toString())
        fields["note_seq"] = JsonPrimitive(inputNoteSeq.toString())
        fields["note_dur"] = JsonPrimitive(inputDuration.toString())
        fields["note_dur_seq"] = JsonPrimitive(phonemeDurSeq.toString())
        fields["note_slur"] = JsonPrimitive(inputSlur.toString())
        fields["is_slur_seq"] = JsonPrimitive(isSlurSeq.toString())
        fields["ph_dur"] =
            if (phonemeDurEnabled) JsonPrimitive(phonemeDurSeq.toString()) else JsonNull
        fields["ph_num"] = JsonPrimitive(rotatedCounts.joinToString(" "))
        fields["f0_timestep"] = JsonPrimitive(PITCH_STEP_SECONDS.toString())
        fields["f0_seq"] =
            if (f0Sequence != null) JsonPrimitive(f0Sequence.joinToString(" ")) else JsonNull
        fields["input_type"] = JsonPrimitive("phoneme")
        fields["offset"] = JsonPrimitive(0)
        return JsonObject(fields)
    }

    private fun encodePitch(
        track: Track,
        transformer: TickTimeTransformer,
        totalDurationMs: Int,
    ): List<String>? {
        val pitch = track.pitch ?: return null
        val data = pitch.getAbsoluteData(track.notes) ?: return null
        val valid = data.mapNotNull { (tick, value) -> value?.let { tick to it } }
        if (valid.isEmpty()) return null
        val totalSecs = totalDurationMs / 1000.0
        val sampleCount = totalDurationMs / 5
        if (sampleCount <= 0) return null
        val result = mutableListOf<String>()
        for (index in 0 until sampleCount) {
            val secs = index * PITCH_STEP_SECONDS
            val tick = transformer.secToTick(secs)
            if (secs > totalSecs + PITCH_STEP_SECONDS) break
            val value = valueAt(valid, tick.toDouble())
            result.add(midiToHz(value).format1())
        }
        return result.ifEmpty { null }
    }

    private fun valueAt(
        points: List<Pair<Long, Double>>,
        tick: Double,
    ): Double {
        var left: Pair<Long, Double>? = null
        var right: Pair<Long, Double>? = null
        for (point in points) {
            if (point.first <= tick) {
                left = point
            } else {
                right = point
                break
            }
        }
        if (left == null) return points.first().second
        if (right == null) return points.last().second
        if (right.first == left.first) return left.second
        val ratio = (tick - left.first) / (right.first - left.first)
        return (1 - ratio) * left.second + ratio * right.second
    }

    private fun Double.format1(): String {
        val rounded = (this * 10).roundToInt() / 10.0
        val text = rounded.toString()
        return if ('.' in text) text else "$text.0"
    }

    private fun symbolRemovedLyric(lyric: String): String {
        if (lyric.length <= 1) return lyric
        val blacklist = listOf(",", ".", "?", "!")
        return lyric.filterNot { it.toString() in blacklist }
    }

    private fun lyricToPinyin(lyric: String): String {
        val converted = lyric.toPinyinSyllables()
        return converted.substringBefore(' ').ifEmpty { lyric }
    }

    private fun hzToMidi(hz: Double): Double = A4_KEY + KEY_IN_OCTAVE * (ln(hz / A4_FREQUENCY) / ln(2.0))

    private fun midiToHz(midi: Double): Double = A4_FREQUENCY * 2.0.pow((midi - A4_KEY) / KEY_IN_OCTAVE)

    private val noteNames = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    private fun midiToNote(midi: Int): String {
        val octave = midi / KEY_IN_OCTAVE - 1
        return "${noteNames[((midi % KEY_IN_OCTAVE) + KEY_IN_OCTAVE) % KEY_IN_OCTAVE]}$octave"
    }

    private fun note2Midi(note: String): Int? {
        val match = Regex("^([A-Ga-g])([#b!]*)([+-]?\\d+)?$").find(note.trim()) ?: return null
        val pitch =
            when (match.groupValues[1].uppercase()) {
                "C" -> 0
                "D" -> 2
                "E" -> 4
                "F" -> 5
                "G" -> 7
                "A" -> 9
                "B" -> 11
                else -> return null
            }
        val accidental =
            match.groupValues[2].fold(0) { acc, ch ->
                acc +
                    when (ch) {
                        '#' -> 1
                        'b', '!' -> -1
                        else -> 0
                    }
            }
        val octave = match.groupValues[3].toIntOrNull() ?: 0
        return KEY_IN_OCTAVE * (octave + 1) + pitch + accidental
    }

    private fun round6(value: Double): Double = (value * 1_000_000).roundToLong() / 1_000_000.0

    private fun JsonObject.double(key: String): Double? =
        (this[key] as? JsonPrimitive)?.let { if (it.isString) it.content.toDoubleOrNull() else it.doubleOrNull }

    private fun JsonObject.stringList(key: String): List<String> {
        val element = this[key] ?: return listOf()
        return when (element) {
            is JsonNull -> listOf()
            is JsonArray ->
                element.mapNotNull {
                    when (it) {
                        is JsonNull -> null
                        is JsonPrimitive -> it.content
                        else -> it.toString()
                    }
                }
            is JsonPrimitive ->
                if (element.isString) {
                    element.content
                        .trim()
                        .split(Regex("\\s+"))
                        .filter { it.isNotEmpty() }
                } else {
                    listOf(element.content)
                }
            else -> listOf()
        }
    }

    private fun JsonObject.doubleList(key: String): List<Double> {
        val element = this[key] ?: return listOf()
        return when (element) {
            is JsonNull -> listOf()
            is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.doubleOrNull }
            is JsonPrimitive ->
                element.content
                    .trim()
                    .split(Regex("\\s+"))
                    .mapNotNull { it.toDoubleOrNull() }
            else -> listOf()
        }
    }

    private fun JsonObject.intList(key: String): List<Int> {
        val element = this[key] ?: return listOf()
        return when (element) {
            is JsonNull -> listOf()
            is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.content?.toIntOrNull() }
            is JsonPrimitive ->
                element.content
                    .trim()
                    .split(Regex("\\s+"))
                    .mapNotNull { it.toIntOrNull() }
            else -> listOf()
        }
    }
}
