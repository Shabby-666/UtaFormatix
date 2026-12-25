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
import core.process.pitch.getAbsoluteData
import core.util.addInt
import core.util.nameWithoutExtension
import core.util.readAsArrayBuffer
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.DataView
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import org.w3c.files.Blob
import org.w3c.files.BlobPropertyBag
import org.w3c.files.File
import kotlin.math.roundToInt

/**
 * Muta project file (.mtp), ported from LibreSVIP's `mtp` plugin.
 *
 * The file is a little-endian binary format.
 */
object Mtp {
    private const val TRACK_TYPE_TALK = 1
    private const val TRACK_TYPE_SONG = 2
    private const val TRACK_TYPE_AUDIO = 3
    private const val FILE_VERSION = 101
    private const val KEY_SUM = 139
    private const val LINE_BREAK = 0x0A.toByte()
    private const val PITCH_REST = 12900
    private const val PITCH_OFFSET = 1200

    private data class MtpSongPart(
        val start: Long,
        val length: Long,
        val notes: List<MtpNote>,
        val pitchData: List<Pair<Long, Int>>,
    )

    private data class MtpNote(
        val start: Int,
        val length: Long,
        val key: Long,
        val lyric: String,
        val phoneme: String,
    )

    private class BinaryReader(
        private val buffer: ArrayBuffer,
    ) {
        private val view = DataView(buffer)
        var index = 0
            private set

        fun readUInt8(): Int = view.getUint8(index).toInt().also { index += 1 }

        fun readUInt16(): Int = view.getUint16(index, littleEndian = true).toInt().also { index += 2 }

        fun readInt32(): Int = view.getInt32(index, littleEndian = true).also { index += 4 }

        fun readUInt32(): Long = view.getUint32(index, littleEndian = true).toLong().also { index += 4 }

        fun skip(length: Int) {
            index += length
        }

        fun readLineBreak() {
            index += 1
        }

        fun readUtf16Le(byteLength: Int): String {
            val builder = StringBuilder()
            repeat(byteLength / 2) {
                builder.append(readUInt16().toChar())
            }
            return builder.toString().trimEnd('\u0000')
        }

        fun readUtf8(length: Int): String {
            val bytes = Uint8Array(buffer.slice(index, index + length))
            index += length
            return ByteArray(bytes.length) { bytes.get(it) }.decodeToString()
        }
    }

    private fun BinaryReader.readArrayCount(): Int {
        readLineBreak()
        return readUInt32().toInt()
    }

    suspend fun parse(
        file: File,
        params: ImportParams,
    ): Project {
        val reader =
            runCatching { BinaryReader(file.readAsArrayBuffer()) }
                .getOrElse { throw IllegalFileException.IllegalMtpFile() }
        try {
            reader.readUInt32() // file version
            val tempos =
                List(reader.readArrayCount()) {
                    reader.readLineBreak()
                    Tempo(reader.readInt32().toLong(), reader.readUInt32() / 100.0)
                }
            val timeSignatures =
                List(reader.readArrayCount()) {
                    reader.readLineBreak()
                    TimeSignature(reader.readInt32(), reader.readUInt32().toInt(), reader.readUInt32().toInt())
                }
            val tracks = mutableListOf<Track>()
            repeat(reader.readArrayCount()) {
                reader.readLineBreak()
                parseTrack(reader, tracks)
            }
            val normalizedTimeSignatures =
                timeSignatures.sortedBy { it.measurePosition }.let { list ->
                    if (list.isEmpty() || list.first().measurePosition > 0) {
                        listOf(
                            TimeSignature(0, list.firstOrNull()?.numerator ?: 4, list.firstOrNull()?.denominator ?: 4),
                        ) +
                            list
                    } else {
                        list
                    }
                }
            return Project(
                format = Format.Mtp,
                inputFiles = listOf(file),
                name = file.nameWithoutExtension,
                tracks = tracks,
                timeSignatures = normalizedTimeSignatures,
                tempos = tempos.ifEmpty { listOf(Tempo.default) },
                measurePrefix = 0,
                importWarnings = listOf(),
            )
        } catch (e: IllegalFileException) {
            throw e
        } catch (e: Throwable) {
            throw IllegalFileException.IllegalMtpFile()
        }
    }

    private fun parseTrack(
        reader: BinaryReader,
        tracks: MutableList<Track>,
    ) {
        val trackType = reader.readUInt32().toInt()
        val sequenceCount = reader.readUInt32().toInt()
        reader.readLineBreak()
        reader.readUInt32() // mute
        reader.readUInt32() // solo
        reader.readUInt32() // volume
        reader.readUInt32() // pan
        val name = reader.readUtf16Le(12)
        reader.skip(52)
        repeat(sequenceCount) {
            when (trackType) {
                TRACK_TYPE_SONG -> {
                    val part = parseSongPart(reader)
                    tracks.add(
                        Track(
                            id = tracks.size,
                            name = name.ifEmpty { "Track ${tracks.size + 1}" },
                            notes =
                                part.notes.mapIndexed { index, note ->
                                    Note(
                                        id = index,
                                        key = (KEY_SUM - note.key).toInt(),
                                        lyric = note.lyric.ifEmpty { DEFAULT_LYRIC },
                                        tickOn = note.start + part.start,
                                        tickOff = note.start + part.start + note.length,
                                    )
                                },
                            pitch = parsePitch(part),
                        ),
                    )
                }

                TRACK_TYPE_AUDIO -> {
                    reader.readLineBreak()
                    reader.readUInt32() // start
                    reader.readUInt32() // length
                    reader.readUtf8(reader.readUInt32().toInt()) // file path
                }

                TRACK_TYPE_TALK -> {
                    parseTalkPart(reader)
                }

                else -> throw IllegalFileException.IllegalMtpFile()
            }
        }
    }

    private fun parseSongPart(reader: BinaryReader): MtpSongPart {
        reader.readLineBreak()
        val start = reader.readUInt32()
        val length = reader.readUInt32()
        reader.readUtf16Le(516) // singer name
        reader.readUInt32() // speaker id
        val notes =
            List(reader.readArrayCount()) {
                reader.readLineBreak()
                MtpNote(
                    start = reader.readInt32(),
                    length = reader.readUInt32(),
                    key = reader.readUInt32(),
                    lyric = reader.readUtf16Le(16),
                    phoneme = reader.readUtf16Le(16),
                ).also {
                    reader.skip(5 * 8) // note timing data
                }
            }
        repeat(8) { paramIndex ->
            val count = reader.readArrayCount()
            val points =
                List(count) {
                    reader.readLineBreak()
                    reader.readInt32().toLong() to reader.readInt32()
                }
            if (paramIndex == 3) {
                return MtpSongPart(start, length, notes, points)
            }
        }
        return MtpSongPart(start, length, notes, listOf())
    }

    private fun parseTalkPart(reader: BinaryReader) {
        reader.readLineBreak()
        reader.readUInt32() // start
        reader.readUInt32() // length
        reader.readUtf16Le(516) // talker name
        reader.readUInt32() // speaker id
        reader.readLineBreak()
        reader.readUtf8(reader.readUInt32().toInt()) // text
        reader.readLineBreak()
        reader.skip(8) // volume, speed, tone, quality, normal, happiness, sadness, reserved
        repeat(reader.readArrayCount()) {
            reader.readLineBreak()
            reader.readUInt8() // volume
            reader.readUInt16() // pos1
            reader.readUInt8() // length
            reader.readUInt16() // pos2
            reader.readUInt32() // pitch
            reader.readUtf8(reader.readUInt32().toInt()) // phoneme
        }
    }

    private fun parsePitch(part: MtpSongPart): Pitch? {
        if (part.pitchData.isEmpty()) return null
        val data =
            part.pitchData.map { (time, value) ->
                (time + part.start) to
                    if (value > 0 && value < PITCH_REST) (value + PITCH_OFFSET) / 100.0 else null
            }
        return Pitch(data, isAbsolute = true)
    }

    suspend fun generate(project: Project): ExportResult {
        val bytes = mutableListOf<Byte>()
        bytes.addInt(FILE_VERSION)
        // tempos
        bytes.add(LINE_BREAK)
        bytes.addInt(project.tempos.size)
        project.tempos.forEach {
            bytes.add(LINE_BREAK)
            bytes.addInt(it.tickPosition.toInt())
            bytes.addInt((it.bpm * 100).roundToInt())
        }
        // time signatures
        bytes.add(LINE_BREAK)
        bytes.addInt(project.timeSignatures.size)
        project.timeSignatures.forEach {
            bytes.add(LINE_BREAK)
            bytes.addInt(it.measurePosition)
            bytes.addInt(it.numerator)
            bytes.addInt(it.denominator)
        }
        // tracks
        bytes.add(LINE_BREAK)
        bytes.addInt(project.tracks.size)
        project.tracks.forEachIndexed { index, track ->
            bytes.addTrack(track, index)
        }
        bytes.add(LINE_BREAK)
        val content = Uint8Array(bytes.toTypedArray())
        val blob = Blob(arrayOf(content), BlobPropertyBag("application/octet-stream"))
        return ExportResult(blob, Format.Mtp.getFileName(project.name), listOf())
    }

    private fun MutableList<Byte>.addTrack(
        track: Track,
        index: Int,
    ) {
        add(LINE_BREAK)
        addInt(TRACK_TYPE_SONG)
        addInt(1) // sequence count
        add(LINE_BREAK)
        addInt(0) // mute
        addInt(0) // solo
        addInt(50) // volume
        addInt(50) // pan
        addUtf16Le("Song${index + 1}", 12)
        repeat(52) { add(0) }
        // song track data
        add(LINE_BREAK)
        addInt(0) // start
        addInt((track.notes.maxOfOrNull { it.tickOff } ?: 0).toInt()) // length
        addUtf16Le("", 516) // singer name
        addInt(0) // speaker id
        // notes
        val notes = track.notes.dropDanglingTies()
        add(LINE_BREAK)
        addInt(notes.size)
        notes.forEach {
            add(LINE_BREAK)
            addInt(it.tickOn.toInt())
            addInt(it.length.toInt())
            addInt(KEY_SUM - it.key)
            addUtf16Le(it.lyric, 16)
            addUtf16Le(generatePhoneme(it), 16)
            repeat(5) {
                addInt(0)
                addInt(0)
            }
        }
        // params: unknown, pitch range, volume, pitch, vibrato amplitude range/data, vibrato frequency range/data
        addIntArray(listOf())
        addIntArray(listOf())
        addIntArray(listOf())
        addIntArray(generatePitchPoints(track))
        addIntArray(listOf())
        addIntArray(listOf())
        addIntArray(listOf())
        addIntArray(listOf())
    }

    private fun MutableList<Byte>.addIntArray(points: List<Pair<Long, Int>>) {
        add(LINE_BREAK)
        addInt(points.size)
        points.forEach {
            add(LINE_BREAK)
            addInt(it.first.toInt())
            addInt(it.second)
        }
    }

    private fun generatePitchPoints(track: Track): List<Pair<Long, Int>> {
        val pitch = track.pitch ?: return listOf()
        val data = pitch.getAbsoluteData(track.notes) ?: return listOf()
        return data
            .associate { (tick, value) ->
                tick to
                    if (value == null) {
                        PITCH_REST
                    } else {
                        (value * 100 - PITCH_OFFSET).roundToInt().coerceIn(1, PITCH_REST - 1)
                    }
            }.toList()
    }

    private fun generatePhoneme(note: Note): String {
        val result =
            when {
                note.lyric == "-" -> "-"
                note.lyric.matches(Regex("[a-zA-Z]+")) -> note.phoneme ?: note.lyric
                note.lyric.any { it in '\u4e00'..'\u9fff' } -> note.lyric.toPinyinSyllables()
                else -> ""
            }
        return if (result.length > 8) "" else result
    }

    private fun List<Note>.dropDanglingTies(): List<Note> {
        val kept = mutableListOf<Note>()
        var previousEnd: Long? = null
        for (note in this) {
            if (note.lyric == "-" && note.tickOn != previousEnd) continue
            kept.add(note)
            previousEnd = note.tickOff
        }
        return kept
    }

    private fun MutableList<Byte>.addUtf16Le(
        text: String,
        byteLength: Int,
    ) {
        val chars = text.take(byteLength / 2)
        chars.forEach {
            add((it.code and 0xFF).toByte())
            add((it.code shr 8 and 0xFF).toByte())
        }
        repeat(byteLength - chars.length * 2) { add(0) }
    }
}
